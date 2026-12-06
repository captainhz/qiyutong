package com.babeltower.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.IBinder;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.*;

public final class MainActivity extends Activity implements RealtimeTranslator.Listener {
    private Preferences prefs;
    private TranslationService session;
    private boolean bound;
    private final ServiceConnection connection=new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName name,IBinder binder) {
            if(!(binder instanceof TranslationService.LocalBinder)) return;
            session=((TranslationService.LocalBinder)binder).service();
            if(foreground) session.attach(MainActivity.this);
        }
        @Override public void onServiceDisconnected(ComponentName name) {
            session=null;
            state(RealtimeTranslator.State.IDLE,"同传已停止");
        }
    };
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final CaptionBuffer source=new CaptionBuffer(), target=new CaptionBuffer();
    private TextView sourceText,targetText,status,engine,sourceHint;
    private SubtitleScrollView sourceScroll,targetScroll;
    private Button start, clear;
    private Button swap;
    private LinearLayout captionPanels, chinesePanel, englishPanel;
    private CheckBox follow;
    private SubtitleScrollView reviewLeader;
    private boolean syncingReview;
    private ProgressBar volume;
    private boolean paintQueued,foreground,inkMode;
    private long lastLevelPaint;
    private final Runnable paint=() -> { paintQueued=false; renderCaptions(); };
    private final Runnable clock=new Runnable() {
        public void run() {
            updateEngine();
            if(active()) ui.postDelayed(this,inkMode?5000:1000);
        }
    };
    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        prefs=new Preferences(this); inkMode=prefs.inkMode(); Ui.configure(this);
        if (StationCopies.linkedFolder(this) != null) StationCopies.syncAll(this, null);
        LinearLayout window=Ui.column(this); window.setBackgroundColor(Ui.BG);
        LinearLayout root=Ui.column(this); root.setBackgroundColor(Ui.BG); root.setPadding(d(12),d(6),d(12),d(6));
        window.addView(root,new LinearLayout.LayoutParams(-1,-1));
        setContentView(window); Ui.applySystemInsets(window);
        LinearLayout header=new LinearLayout(this); header.setGravity(Gravity.CENTER_VERTICAL);
        android.view.View.OnClickListener returnHome=v -> {
            Intent home=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                startActivity(home);
            } catch (android.content.ActivityNotFoundException e) {
                moveTaskToBack(true);
            }
        };
        ImageView icon=new ImageView(this); icon.setImageResource(com.babeltower.app.R.drawable.ic_mark);
        icon.setContentDescription("返回系统主界面");
        icon.setOnClickListener(returnHome);
        header.addView(icon,new LinearLayout.LayoutParams(d(36),d(36)));
        LinearLayout brand=Ui.column(this); brand.setPadding(d(8),0,0,0);
        TextView title=Ui.title(this,"祺语通",23);
        String subtitle="竺总专用同传系统";
        android.text.SpannableString heading=new android.text.SpannableString("祺语通  "+subtitle);
        int subtitleStart=heading.length()-subtitle.length();
        heading.setSpan(new android.text.style.RelativeSizeSpan(13f/23f),
            subtitleStart,heading.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        heading.setSpan(new android.text.style.ForegroundColorSpan(Ui.MUTED),
            subtitleStart,heading.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        title.setText(heading);
        title.setContentDescription(heading+"，返回系统主界面");
        title.setOnClickListener(returnHome);
        brand.addView(title,new LinearLayout.LayoutParams(-2,-2));
        engine=Ui.text(this,"",10,Ui.MUTED); brand.addView(engine);
        header.addView(brand,new LinearLayout.LayoutParams(0,-2,1));
        Button records=Ui.button(this,"记录",false);
        records.setContentDescription("字幕记录");
        header.addView(records,new LinearLayout.LayoutParams(d(64),d(48)));
        records.setOnClickListener(v -> startActivity(new Intent(this,TranscriptHistoryActivity.class)));
        Button settings=Ui.button(this,"设置",false);
        LinearLayout.LayoutParams settingsLayout=new LinearLayout.LayoutParams(d(64),d(48));
        settingsLayout.setMarginStart(d(16));
        header.addView(settings,settingsLayout);
        settings.setOnClickListener(v -> startActivity(new Intent(this,SettingsActivity.class)));
        root.addView(header);
        status=Ui.text(this,"准备就绪 · 点击开始聆听",12,Ui.MINT);
        status.setMinHeight(d(24)); status.setMaxLines(2); root.addView(status,Ui.full(this,4));
        status.setOnClickListener(v -> {
            AlertDialog.Builder dialog = new AlertDialog.Builder(this).setTitle("翻译状态").setMessage(status.getText());
            if(session==null || !session.hasPendingSave()) dialog.setPositiveButton("知道了",null);
            else dialog.setNegativeButton("关闭",null).setPositiveButton("重试保存",(d,w) -> {
                if (session!=null && session.savePending()) status.setText("字幕记录已保存");
            });
            dialog.show();
        });
        volume=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal); volume.setMax(100);
        volume.setProgressTintList(android.content.res.ColorStateList.valueOf(Ui.MINT));
        root.addView(volume,new LinearLayout.LayoutParams(-1,d(3)));
        CaptionViewport captions=new CaptionViewport(this);
        captionPanels=captions.content;
        root.addView(captions,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout upper=panel(captions.content,"中文译文","",true); chinesePanel=upper;
        targetScroll=new SubtitleScrollView(); targetScroll.setFillViewport(true);
        targetText=caption(true); targetScroll.addView(targetText); upper.addView(targetScroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout lower=panel(captions.content,"英文原文","外语 · 自动识别",false); englishPanel=lower;
        sourceScroll=new SubtitleScrollView(); sourceScroll.setFillViewport(true);
        sourceText=caption(false); sourceScroll.addView(sourceText); lower.addView(sourceScroll,new LinearLayout.LayoutParams(-1,0,1));
        applyCaptionOrder();
        LinearLayout tools=new LinearLayout(this); tools.setGravity(Gravity.CENTER_VERTICAL);
        icon.setImageTintList(android.content.res.ColorStateList.valueOf(Ui.MINT));
        clear=Ui.button(this,"清除字幕",false);
        clear.setTextSize(14);
        clear.setSingleLine(true);
        clear.setHorizontallyScrolling(false);
        clear.setLetterSpacing(0);
        if(android.os.Build.VERSION.SDK_INT>=26)
            clear.setAutoSizeTextTypeUniformWithConfiguration(10,14,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        else clear.addOnLayoutChangeListener((view,left,top,right,bottom,oldLeft,oldTop,oldRight,oldBottom) -> {
            float max=android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP,14,getResources().getDisplayMetrics());
            float available=clear.getWidth()-clear.getCompoundPaddingLeft()-clear.getCompoundPaddingRight();
            float natural=clear.getPaint().measureText(clear.getText().toString())*max/clear.getTextSize();
            if(available>0 && natural>0) clear.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,max*Math.min(1,available/natural));
        });
        clear.setMinWidth(0); clear.setMinimumWidth(0);
        clear.setOnClickListener(v -> clearDisplay());
        LinearLayout.LayoutParams clearParams=new LinearLayout.LayoutParams(0,-1,1);
        clearParams.setMarginEnd(d(12));
        tools.addView(clear,clearParams);
        start=Ui.button(this,"开始聆听",true);
        start.setTextSize(14); start.setLetterSpacing(0);
        start.setMinWidth(0); start.setMinimumWidth(0);
        start.setSingleLine(true);
        tools.addView(start,new LinearLayout.LayoutParams(0,-1,2));
        root.addView(tools,Ui.full(this,8));
        start.setOnClickListener(v -> {
            if(active()) session.finish();
            else requestStart();
        });
        follow.setOnCheckedChangeListener((button,checked) -> {
            follow.setText(checked?"跟随":"回到最新");
            if(checked) scrollToEnd();
        });
        renderCaptions(); updateEngine();
        bound=bindService(new Intent(this,TranslationService.class),connection,BIND_AUTO_CREATE);
    }

    private boolean active() { return session!=null && session.active(); }
    private final class SubtitleScrollView extends ScrollView {
        private final int touchSlop = android.view.ViewConfiguration.get(MainActivity.this).getScaledTouchSlop();
        private float downY;
        private int anchor = -1;
        private int lineInset;

        SubtitleScrollView() { super(MainActivity.this); }

        @Override public boolean dispatchTouchEvent(MotionEvent event) {
            if(event.getActionMasked()==MotionEvent.ACTION_DOWN) {
                downY=event.getY();
                if (reviewLeader != null && reviewLeader != this) reviewLeader.fling(0);
                reviewLeader=this;
            }
            if(event.getActionMasked()==MotionEvent.ACTION_MOVE && follow!=null && follow.isChecked()
                    && event.getY()-downY>touchSlop && canScrollVertically(-1)) follow.setChecked(false);
            return super.dispatchTouchEvent(event);
        }

        @Override protected void onScrollChanged(int x, int y, int oldX, int oldY) {
            super.onScrollChanged(x, y, oldX, oldY);
            if (!syncingReview && reviewLeader == this && follow != null && !follow.isChecked()) syncReview(this);
        }

        @Override public boolean requestChildRectangleOnScreen(View child, Rect rectangle, boolean immediate) {
            // The selectable text can ask to show its cursor after a subtitle update.
            if (follow.isChecked()) return false;
            return super.requestChildRectangleOnScreen(child, rectangle, immediate);
        }

        @Override protected void onLayout(boolean changed,int left,int top,int right,int bottom) {
            super.onLayout(changed,left,top,right,bottom);
            if(follow!=null && follow.isChecked()) latest();
            else if(anchor>=0) {
                TextView text=(TextView)getChildAt(0);
                android.text.Layout layout=text.getLayout();
                if(layout!=null) {
                    int line=layout.getLineForOffset(Math.min(anchor,text.length()));
                    scrollTo(0,layout.getLineTop(line)+lineInset);
                }
            }
            anchor=-1;
            if (reviewLeader == this && !follow.isChecked()) post(() -> {
                if (reviewLeader == this && !follow.isChecked()) syncReview(this);
            });
        }

        void preserveReview(TextView view,String next) {
            if(follow.isChecked() || getScrollY()==0 || view.getLayout()==null) return;
            String old=view.getText().toString();
            if(next.startsWith(old)) return;
            android.text.Layout layout=view.getLayout();
            int line=layout.getLineForVertical(getScrollY());
            int offset=Math.min(layout.getLineStart(line),old.length());
            String excerpt=old.substring(offset,Math.min(offset+64,old.length()));
            int found=excerpt.isEmpty()?-1:next.indexOf(excerpt);
            anchor=Math.max(0,found);
            lineInset=found>=0?getScrollY()-layout.getLineTop(line):0;
        }

        void latest() {
            if(getChildCount()!=0) scrollTo(0,Math.max(0,getChildAt(0).getHeight()-getHeight()));
        }
    }

    private void syncReview(SubtitleScrollView leader) {
        SubtitleScrollView other = leader == sourceScroll ? targetScroll : sourceScroll;
        TextView text = leader == sourceScroll ? sourceText : targetText;
        TextView peer = leader == sourceScroll ? targetText : sourceText;
        if (other == null || text.getLayout() == null || peer.getLayout() == null) return;
        int position = Math.max(0, leader.getScrollY() - text.getPaddingTop());
        int line = text.getLayout().getLineForVertical(position);
        int offset = text.getLayout().getLineStart(line);
        int counterpart = session == null ? -1 : session.counterpart(leader == sourceScroll,
                text.getText().toString(), peer.getText().toString(), offset);
        int destination;
        if (counterpart >= 0) {
            int peerLine = peer.getLayout().getLineForOffset(Math.min(counterpart, peer.length()));
            destination = peer.getLayout().getLineTop(peerLine) + peer.getPaddingTop();
        } else {
            int range = Math.max(0, text.getHeight() - leader.getHeight());
            int peerRange = Math.max(0, peer.getHeight() - other.getHeight());
            destination = range == 0 ? 0 : Math.round((float)leader.getScrollY() / range * peerRange);
        }
        syncingReview = true;
        try { other.scrollTo(0, destination); }
        finally { syncingReview = false; }
    }

    private void clearDisplay() {
        source.clear();
        target.clear();
        if(session!=null) session.clearCaptions();
        follow.setChecked(true);
        renderCaptions();
        if(!active() && (session==null || !session.hasPendingSave())) status.setText("屏幕字幕已清空");
    }

    private int d(int n) { return Ui.dp(this,n); }
    private void applyCaptionOrder() {
        LinearLayout first=prefs.chineseFirst()?chinesePanel:englishPanel;
        if(captionPanels.getChildAt(0)!=first) {
            LinearLayout last=prefs.chineseFirst()?englishPanel:chinesePanel;
            captionPanels.bringChildToFront(last);
        }
        swap.setContentDescription(prefs.chineseFirst()?"切换为英文在上":"切换为中文在上");
    }
    private LinearLayout panel(LinearLayout root,String label,String hint,boolean translated) {
        LinearLayout p=Ui.column(this); p.setPadding(d(12),d(5),d(12),d(5));
        p.setBackground(Ui.box(this,translated ? Ui.TARGET : Ui.PANEL,16));
        LinearLayout titles=new LinearLayout(this); titles.setGravity(Gravity.CENTER_VERTICAL);
        TextView title=Ui.text(this,label,12,translated?Ui.MINT:Ui.GOLD); title.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        titles.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        if(translated) {
            follow=new CheckBox(this); follow.setText("跟随"); follow.setTextSize(12);
            follow.setTextColor(Ui.MUTED); follow.setChecked(true);
            follow.setContentDescription("自动跟随最新字幕"); follow.setMinHeight(d(48));
            follow.setButtonTintList(android.content.res.ColorStateList.valueOf(Ui.MINT));
            titles.addView(follow,new LinearLayout.LayoutParams(-2,-2));
            swap=Ui.button(this,"上下切换",false);swap.setTextSize(12);swap.setSingleLine(true);
            LinearLayout.LayoutParams swapParams=new LinearLayout.LayoutParams(-2,-2);swapParams.setMarginStart(d(8));
            titles.addView(swap,swapParams);
            swap.setOnClickListener(v -> {
                prefs.chineseFirst(!prefs.chineseFirst());
                applyCaptionOrder();
                follow.setChecked(true);
                renderCaptions();
                scrollToEnd();
            });
        } else {
            sourceHint=Ui.text(this,hint,10,Ui.MUTED); titles.addView(sourceHint);
        }
        titles.setMinimumHeight(d(48));
        p.addView(titles); LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,0,1); lp.topMargin=d(6); root.addView(p,lp); return p;
    }
    private TextView caption(boolean translated) {
        TextView t=Ui.text(this,"",prefs.fontSize(),translated?Ui.TEXT:android.graphics.Color.rgb(217,226,225));
        t.setLineSpacing(d(5),1.12f);
        t.setTextIsSelectable(true);
        updateCaptionPadding(t);
        return t;
    }

    private void updateCaptionPadding(TextView text) {
        // Keep the reading edge two lines above the bottom without adding text to the transcript.
        text.setPadding(0,d(5),0,d(3)+2*text.getLineHeight());
    }
    private void requestStart() {
        if(session==null) { status.setText("同传服务尚未就绪，请稍后重试"); return; }
        if (!session.savePending()) { status.setText("字幕保存失败 · 点击此处重试"); return; }
        if(prefs.englishClassroom() && !EngineConfig.supportsClassroom(prefs.provider())) {
            new AlertDialog.Builder(this).setTitle("当前引擎不支持英语课堂模式")
                .setMessage("请在设置中选择千问或豆包，或关闭英语课堂模式使用当前引擎。")
                .setNegativeButton("取消",null).setPositiveButton("去设置",(dialog,which) ->
                    startActivity(new Intent(this,SettingsActivity.class))).show();
            return;
        }
        if(!prefs.hasKey(prefs.provider())) {
            new AlertDialog.Builder(this).setTitle("先连接翻译引擎")
                .setMessage("在设置中填入当前引擎的 API Key，然后回到这里开始。无需同时配置两家。")
                .setNegativeButton("稍后",null).setPositiveButton("去设置",(dialog,which) -> startActivity(new Intent(this,SettingsActivity.class))).show(); return;
        }
        if(!prefs.consent()) {
            new AlertDialog.Builder(this).setTitle("开始前，请确认")
                .setMessage("音频将直接发送给当前引擎「"+EngineConfig.name(prefs.provider())+"」，可能跨境处理并产生 API 费用。祺语通将字幕保存为本机文字记录。音频仅用于实时处理。请确认已征得说话人的同意。\n\n返回系统桌面后同传会继续。息屏或休眠时会停止收音并保存已收到的字幕。模型译文可能有误。")
                .setNegativeButton("取消",null).setPositiveButton("同意并继续",(dialog,which) -> { prefs.consent(true); requestStart(); }).show(); return;
        }
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},7); return;
        }
        begin();
    }
    private void begin() {
        if(!foreground || session==null || active()) return;
        try {
            String key=prefs.key(prefs.provider());
            if(key.isEmpty()) { status.setText("请先在设置中保存 API Key"); return; }
            session.attach(this);
            source.clear(); target.clear(); follow.setChecked(true); renderCaptions();
            session.begin(prefs.engineConfig(),key);
        } catch(Exception e) {
            status.setText("Key 无法读取或格式无效，请到设置中重新保存；没有发送音频");
        }
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results) {
        super.onRequestPermissionsResult(request,permissions,results);
        if(request==7) {
            if(results.length>0 && results[0]==PackageManager.PERMISSION_GRANTED) {
                // Some vendor ROMs resume the Activity after delivering this callback.
                ui.post(() -> { if(foreground) begin(); });
            } else new AlertDialog.Builder(this).setTitle("需要麦克风权限")
                .setMessage("没有权限就无法识别外语。请在系统的应用权限设置中允许祺语通使用麦克风，再点击开始。")
                .setPositiveButton("知道了",null).show();
        }
    }
    @Override public void state(RealtimeTranslator.State state,String message) {
        renderCaptions();
        status.setText(message); status.setTextColor(state==RealtimeTranslator.State.ERROR?Ui.GOLD:Ui.MINT);
        boolean active=active();
        if(!active) volume.setProgress(0);
        start.setText(state==RealtimeTranslator.State.CONNECTING?"取消连接":state==RealtimeTranslator.State.LISTENING?"停止聆听":state==RealtimeTranslator.State.FINISHING?"立即结束":"开始聆听");
        ui.removeCallbacks(clock); updateEngine(); if(active && foreground) ui.postDelayed(clock,1000);
    }
    @Override public void caption(boolean original,String delta) {
        if(original) source.append(delta); else target.append(delta);
        if(!paintQueued) { paintQueued=true; ui.postDelayed(paint,inkMode?350:80); }
    }
    @Override public void snapshot(boolean original,String text) {
        CaptionBuffer buffer=original?source:target;
        buffer.clear(); buffer.append(text);
        if(!paintQueued) { paintQueued=true; ui.postDelayed(paint,inkMode?350:80); }
    }
    @Override public void level(int value) {
        long now=SystemClock.elapsedRealtime();
        if(volume!=null && (!inkMode || (value==0 && !active()) || now-lastLevelPaint>=1000)) {
            volume.setProgress(value);
            lastLevelPaint=now;
        }
    }
    private void renderCaptions() {
        if(sourceText==null) return;
        renderCaption(sourceScroll,sourceText,source.value(),"等待外语语音…");
        renderCaption(targetScroll,targetText,ChineseCaptionText.filter(target.value()),"异语入耳，中文随声");
        clear.setEnabled(!source.value().isEmpty() || !target.value().isEmpty());
    }

    private void renderCaption(SubtitleScrollView scroll,TextView view,String text,String placeholder) {
        String displayed=text.isEmpty()?placeholder:text;
        if(!android.text.TextUtils.equals(view.getText(),displayed)) {
            scroll.preserveReview(view,displayed);
            view.setText(displayed);
            // Fixed-width TextView updates can skip parent layout when measured height stays equal.
            // Run the scroll layout for each new caption so it follows the newly laid out text.
            scroll.requestLayout();
        }
        int color=text.isEmpty()?Ui.MUTED:Ui.TEXT;
        if(view.getCurrentTextColor()!=color) view.setTextColor(color);
    }

    private void scrollToEnd() {
        if(sourceScroll==null || targetScroll==null) return;
        sourceScroll.latest();
        targetScroll.latest();
    }

    private void updateEngine() {
        if(engine==null) return;
        String name=active()?session.engineName():EngineConfig.shortName(prefs.provider());
        if(sourceHint!=null) {
            int language=EngineConfig.indexOf(EngineConfig.LANGUAGES,prefs.sourceLanguage());
            sourceHint.setText(prefs.englishClassroom() && EngineConfig.supportsClassroom(prefs.provider()) ?
                "英语 · 仅课堂发言" : "doubao".equals(prefs.provider()) && language>=0 ?
                EngineConfig.LANGUAGE_NAMES[language]+" · 已指定":"外语 · 自动识别");
        }
        long seconds=active()?Math.max(0,(SystemClock.elapsedRealtime()-session.started())/1000):0;
        String mode=prefs.englishClassroom() && EngineConfig.supportsClassroom(prefs.provider()) ? "  ·  英语课堂" : "  ·  仅字幕";
        engine.setText(name+(active()?String.format(java.util.Locale.ROOT,"  ·  %02d:%02d",seconds/60,seconds%60):mode));
    }
    @Override protected void onResume() {
        super.onResume();
        if(prefs.inkMode()!=inkMode) { recreate(); return; }
        Ui.configure(this); foreground=true;
        if(session!=null) session.attach(this);
        updateEngine();
        sourceText.setTextSize(prefs.fontSize());
        targetText.setTextSize(prefs.fontSize());
        updateCaptionPadding(sourceText);
        updateCaptionPadding(targetText);
    }
    @Override protected void onPause() {
        foreground=false;
        if(session!=null) session.detach(this);
        ui.removeCallbacks(clock);
        super.onPause();
    }
    @Override protected void onDestroy() {
        if(session!=null) session.detach(this);
        if(bound) unbindService(connection);
        ui.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
