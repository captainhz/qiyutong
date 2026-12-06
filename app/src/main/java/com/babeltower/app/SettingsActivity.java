package com.babeltower.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Bundle;
import android.os.Build;
import android.text.InputType;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.*;

public final class SettingsActivity extends Activity {
    private Preferences prefs;
    private LinearLayout credentialArea;
    private ConnectionProbe probe;
    private Button testButton;
    private TextView testStatus;
    private boolean foreground;
    private AlertDialog pendingTest;
    private AlertDialog usbDialog;
    private UsbProvisioning usb;
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        prefs=new Preferences(this); Ui.configure(this); probe=new ConnectionProbe();
        ScrollView scroll=new ScrollView(this); scroll.setFillViewport(true);
        LinearLayout root=Ui.column(this); root.setPadding(d(20),d(16),d(20),d(28)); root.setBackgroundColor(Ui.BG);
        scroll.addView(root); setContentView(scroll); Ui.applySystemInsets(scroll);
        Button back=Ui.button(this,"‹  返回翻译",false); root.addView(back,Ui.full(this,0)); back.setOnClickListener(v -> finish());
        root.addView(Ui.title(this,"连接你的翻译引擎",25),Ui.full(this,24));
        root.addView(Ui.text(this,"祺语通 · 选择一家即可。凭据仅加密保存在本机，音频直接发给所选服务商。",14,Ui.MUTED),Ui.full(this,8));
        root.addView(Ui.title(this,"当前引擎",16),Ui.full(this,24));
        RadioGroup engines=new RadioGroup(this);
        for(int i=0;i<EngineConfig.IDS.length;i++) engines.addView(radio(EngineConfig.NAMES[i],101+i));
        int selected=EngineConfig.indexOf(EngineConfig.IDS,prefs.provider());
        if(selected<0) { selected=0; prefs.provider(EngineConfig.IDS[0]); }
        engines.check(101+selected);
        root.addView(engines);
        CheckBox classroom=new CheckBox(this);
        classroom.setText("英语课堂模式（千问 / 豆包，跳过中文发言）");
        classroom.setTextColor(Ui.TEXT);
        classroom.setMinHeight(d(48));
        classroom.setChecked(prefs.englishClassroom());
        classroom.setOnCheckedChangeListener((button,checked) -> {
            prefs.englishClassroom(checked);
            showCredentials();
        });
        root.addView(classroom);
        Button fromComputer=Ui.button(this,"从电脑配置 Key",false);
        root.addView(fromComputer,Ui.full(this,12));
        fromComputer.setOnClickListener(v -> showUsbPairing());
        credentialArea=Ui.column(this); root.addView(credentialArea);
        showCredentials();
        engines.setOnCheckedChangeListener((g,id) -> {
            int index=id-101;
            if(index>=0 && index<EngineConfig.IDS.length) { prefs.provider(EngineConfig.IDS[index]); showCredentials(); }
        });
        root.addView(Ui.title(this,"显示与墨水屏",17),Ui.full(this,24));
        CheckBox ink=new CheckBox(this); ink.setText("墨水屏高对比模式（白底黑字）"); ink.setTextSize(14); ink.setTextColor(Ui.TEXT);
        ink.setButtonTintList(android.content.res.ColorStateList.valueOf(Ui.MINT));
        ink.setMinHeight(d(48)); ink.setChecked(prefs.inkMode()); root.addView(ink);
        ink.setOnCheckedChangeListener((button,checked) -> { prefs.inkMode(checked); recreate(); });
        root.addView(Ui.text(this,"中英文字幕各占一半，可在主界面切换上下位置。墨水屏模式字幕约 350 ms 刷新一次，收音指示每秒更新。",13,Ui.MUTED),Ui.full(this,6));
        root.addView(Ui.title(this,"字幕字号",17),Ui.full(this,20));
        TextView size=Ui.text(this,prefs.fontSize()+" sp",18,Ui.TEXT); root.addView(size);
        SeekBar font=new SeekBar(this); font.setMax(18); font.setProgress(prefs.fontSize()-18);
        font.setContentDescription("字幕字号");
        font.setPadding(d(24),0,d(24),0);
        GradientDrawable thumb=new GradientDrawable();
        thumb.setShape(GradientDrawable.OVAL);
        thumb.setColor(Ui.MINT);
        thumb.setSize(d(44),d(44));
        font.setThumb(thumb);
        font.setThumbOffset(d(22));
        GradientDrawable track=new GradientDrawable();
        track.setColor(Ui.MUTED);
        track.setAlpha(95);
        track.setCornerRadius(d(5));
        GradientDrawable fill=new GradientDrawable();
        fill.setColor(Ui.MINT);
        fill.setCornerRadius(d(5));
        LayerDrawable progress=new LayerDrawable(new Drawable[]{track,new ClipDrawable(fill,Gravity.START,ClipDrawable.HORIZONTAL)});
        progress.setId(0,android.R.id.background);
        progress.setId(1,android.R.id.progress);
        for(int i=0;i<2;i++) {
            progress.setLayerHeight(i,d(10));
            progress.setLayerGravity(i,Gravity.FILL_HORIZONTAL | Gravity.CENTER_VERTICAL);
        }
        font.setProgressDrawable(progress);
        root.addView(font,new LinearLayout.LayoutParams(-1,d(72)));
        font.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s,int p,boolean u) { prefs.fontSize(18+p); size.setText((18+p)+" sp"); }
            public void onStartTrackingTouch(SeekBar s) {} public void onStopTrackingTouch(SeekBar s) {}
        });
        root.addView(Ui.title(this,"隐私与使用说明",17),Ui.full(this,20));
        root.addView(Ui.text(this,"• 开始后，麦克风音频实时发送给当前服务商，可能跨境处理并产生 API 费用。\n• 原文与译文可能遗漏或出错，不作医疗、法律等关键决策依据。\n• 字幕保存为本机文字记录，支持搜索、导出和删除；返回系统桌面后继续同传，息屏时停止收音并保存字幕。音频仅用于实时处理。\n• 使用前请征得在场说话人的同意。\n• 需要官方 API 可达、账号开通对应模型且有额度；套餐不一定包含 API 用量。\n• 预览模型和协议可能变化，四家尚需在你的设备上用真实 Key 联调。\n• 个人自带 Key 直连不适合公开分发；商业部署应由后端签发短期令牌，勿内嵌主 Key。",14,Ui.MUTED),Ui.full(this,8));
        root.addView(Ui.title(this,"设备诊断",17),Ui.full(this,24));
        root.addView(Ui.text(this,DeviceInfo.describe(this),13,Ui.MUTED),Ui.full(this,8));
        Button copy=Ui.button(this,"复制设备参数",false); root.addView(copy,Ui.full(this,8));
        copy.setOnClickListener(v -> {
            android.content.ClipboardManager clipboard=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("祺语通设备参数",DeviceInfo.describe(this)));
            Toast.makeText(this,"已复制型号、窗口与密度参数，不含 API Key",Toast.LENGTH_SHORT).show();
        });
        root.addView(Ui.title(this,"应用管理",17),Ui.full(this,24));
        root.addView(Ui.text(this,"卸载会清除本机凭据与设置，不会撤销服务商账户的 Key。需要系统再次确认。",13,Ui.MUTED),Ui.full(this,8));
        Button uninstall=Ui.button(this,"卸载祺语通",false); uninstall.setTextColor(Ui.GOLD);
        root.addView(uninstall,Ui.full(this,12)); uninstall.setOnClickListener(v -> confirmUninstall());
    }
    private void showUsbPairing() {
        if (!foreground || usb != null) return;
        cancelProbe("电脑配置期间已暂停连接测试");
        usb = new UsbProvisioning(prefs, new UsbProvisioning.Listener() {
            @Override public void review(boolean beijing, boolean doubao) {
                if (usbDialog == null) return;
                String engines = (beijing ? "千问 · 百炼北京" : "") + (beijing && doubao ? "\n" : "")
                    + (doubao ? "豆包同声传译 2.0" : "");
                usbDialog.setMessage("确认更新以下凭据？\n\n" + engines);
                usbDialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
            }

            @Override public void finished(String message, boolean saved) {
                closeUsbPairing();
                if (saved) showCredentials();
                Toast.makeText(SettingsActivity.this, message, Toast.LENGTH_LONG).show();
            }
        });
        usbDialog = new AlertDialog.Builder(this).setTitle("从电脑配置 Key")
            .setMessage("用 USB 连接 Mac，在电脑配置工具输入此配对码。配对码两分钟有效。\n\n"
                + usb.pairingCode())
            .setNegativeButton("取消", null).setPositiveButton("加密保存", null).create();
        usbDialog.setOnDismissListener(dialog -> { if (usbDialog == dialog) closeUsbPairing(); });
        usbDialog.show();
        usbDialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
        usbDialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(button -> {
            button.setEnabled(false);
            usbDialog.setMessage("正在加密保存…");
            usb.approve();
        });
        usb.start();
    }

    private void closeUsbPairing() {
        if (usb != null) { usb.close(); usb = null; }
        if (usbDialog != null) {
            AlertDialog dialog = usbDialog;
            usbDialog = null;
            dialog.dismiss();
        }
    }

    private void showCredentials() {
        cancelProbe("配置已变更，请重新测试");
        credentialArea.removeAllViews();
        String provider=prefs.provider();
        if("qwen".equals(provider)) {
            credentialArea.addView(Ui.title(this,"千问接入平台",16),Ui.full(this,16));
            select(credentialArea,EngineConfig.QWEN_ENDPOINT_NAMES,
                Math.max(0,EngineConfig.indexOf(EngineConfig.QWEN_ENDPOINTS,prefs.qwenEndpoint())),
                index -> {
                    String value=EngineConfig.QWEN_ENDPOINTS[index];
                    if(!value.equals(prefs.qwenEndpoint())) { prefs.qwenEndpoint(value); showCredentials(); }
                });
            credentialArea.addView(Ui.text(this,"平台/地域必须与 Key 匹配，各平台凭据独立保存。百炼选项使用官方仍支持的 DashScope 兼容域名；千问平台需按量付费 Key，不能使用 Token Plan Key。建议使用短期凭据，过期后需重新配置。",13,Ui.MUTED),Ui.full(this,6));
            addKey(credentialArea,"千问 3.8","qwen",QwenProtocol.MODEL);
        } else if("doubao".equals(provider)) {
            if(prefs.englishClassroom()) {
                credentialArea.addView(Ui.text(this,"英语课堂模式会自动辨别中英文，只保留英文原文和对应的中文译文。",13,Ui.MUTED),Ui.full(this,12));
            } else {
                credentialArea.addView(Ui.title(this,"豆包源语言",16),Ui.full(this,16));
                select(credentialArea,EngineConfig.LANGUAGE_NAMES,
                    Math.max(0,EngineConfig.indexOf(EngineConfig.LANGUAGES,prefs.sourceLanguage())),
                    index -> {
                        String value=EngineConfig.LANGUAGES[index];
                        if(!value.equals(prefs.sourceLanguage())) { prefs.sourceLanguage(value); cancelProbe("源语言已修改，请重新测试"); }
                    });
            }
            credentialArea.addView(Ui.text(this,"请使用火山引擎新版语音控制台 API Key，并开通同声传译 2.0。",13,Ui.MUTED),Ui.full(this,6));
            addKey(credentialArea,"豆包同声传译 2.0","doubao","AST 2.0 · volc.service_type.10053 · S2T");
        } else if("gemini".equals(provider)) addKey(credentialArea,"Google Gemini","gemini",TranslationProtocol.GEMINI_MODEL);
        else addKey(credentialArea,"OpenAI","openai",TranslationProtocol.OPENAI_MODEL);
    }
    interface Choice { void selected(int index); }
    private void select(LinearLayout root,String[] labels,int initial,Choice choice) {
        Spinner spinner=new Spinner(this);
        ArrayAdapter<String> adapter=new ArrayAdapter<String>(this,android.R.layout.simple_spinner_item,labels) {
            private android.view.View color(android.view.View view) { ((TextView)view).setTextColor(Ui.TEXT); view.setBackgroundColor(Ui.BG); return view; }
            @Override public android.view.View getView(int position,android.view.View convert,android.view.ViewGroup parent) { return color(super.getView(position,convert,parent)); }
            @Override public android.view.View getDropDownView(int position,android.view.View convert,android.view.ViewGroup parent) { return color(super.getDropDownView(position,convert,parent)); }
        };
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter); spinner.setSelection(initial);
        root.addView(spinner,new LinearLayout.LayoutParams(-1,d(48)));
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> parent,android.view.View view,int position,long id) {
                if(spinner.getParent()==root) choice.selected(position);
            }
            public void onNothingSelected(AdapterView<?> parent) {}
        });
    }
    private void cancelProbe(String message) {
        if(pendingTest!=null) { pendingTest.dismiss(); pendingTest=null; }
        if(probe!=null) probe.cancel();
        if(testButton!=null) testButton.setText("测试连接（不录音）");
        if(testStatus!=null) { testStatus.setText(message); testStatus.setTextColor(Ui.MUTED); }
    }
    private void requestConnectionTest(EditText input) {
        if(probe.active()) { cancelProbe("测试已取消，连接已释放"); return; }
        final String key;
        final EngineConfig config;
        final boolean unsaved=!input.getText().toString().trim().isEmpty();
        try {
            key=unsaved?input.getText().toString().trim():prefs.key(prefs.provider());
            if(key.isEmpty()) { testStatus.setText("请先输入或保存当前平台的凭据"); return; }
            config=prefs.engineConfig(); config.request(key); // Local format validation only; no network here.
        } catch(Exception e) { testStatus.setText("凭据无法读取或格式不正确；千问不可使用 Token Plan Key"); return; }
        String platform="qwen".equals(config.provider)?"\n平台："+EngineConfig.QWEN_ENDPOINT_NAMES[EngineConfig.indexOf(EngineConfig.QWEN_ENDPOINTS,config.qwenEndpoint)]:"";
        pendingTest=new AlertDialog.Builder(this).setTitle("测试模型连接？")
            .setMessage("引擎："+EngineConfig.name(config.provider)+platform+"\n\n将向所选服务商发送"+(unsaved?"当前输入的凭据（不会自动保存）":"本机已保存的凭据")+"并创建真实模型会话，可能按服务商规则计费。\n\n不启用麦克风、不发送音频。测试通过仅代表凭据及会话配置被服务端接受，不代表翻译质量或音频通路通过。约 25 秒超时；离开设置或切换配置会取消。")
            .setNegativeButton("取消",null).setPositiveButton("开始测试",(dialog,which) -> {
                if(!foreground) return;
                testButton.setText("取消测试"); testStatus.setText("正在连接并验证模型配置…（不录音）");
                probe.start(config,key,(success,message) -> {
                    if(!foreground) return;
                    testButton.setText("测试连接（不录音）"); testStatus.setText(message); testStatus.setTextColor(success?Ui.MINT:Ui.GOLD);
                });
            }).create();
        pendingTest.setOnDismissListener(dialog -> { if(pendingTest==dialog) pendingTest=null; }); pendingTest.show();
    }
    @Override protected void onResume() { super.onResume(); foreground=true; }
    @Override protected void onPause() {
        foreground=false;
        closeUsbPairing();
        if(pendingTest!=null) { pendingTest.dismiss(); pendingTest=null; }
        if(probe!=null && probe.active()) cancelProbe("已离开前台，连接测试取消");
        else if(probe!=null) probe.cancel();
        super.onPause();
    }
    @Override protected void onDestroy() { if(probe!=null) probe.dispose(); super.onDestroy(); }
    private void confirmUninstall() {
        new AlertDialog.Builder(this).setTitle("卸载祺语通？")
            .setMessage("卸载会删除本机保存的 API Key 和设置，但不会注销服务商账户或撤销服务商的 Key。接下来将打开系统卸载确认页面。")
            .setNegativeButton("取消",null).setPositiveButton("继续卸载",(dialog,which) -> {
                try { startActivity(UninstallHelper.intent(this)); }
                catch(android.content.ActivityNotFoundException | SecurityException e) {
                    new AlertDialog.Builder(this).setTitle("系统未开放卸载入口")
                        .setMessage("请在设备系统的应用管理中找到「祺语通」并卸载。部分厂商固件会限制第三方应用发起卸载。")
                        .setPositiveButton("知道了",null).show();
                }
            }).show();
    }
    private int d(int n) { return Ui.dp(this,n); }
    private RadioButton radio(String text,int id) {
        RadioButton b=new RadioButton(this); b.setText(text); b.setTextColor(Ui.TEXT); b.setTextSize(14); b.setId(id); b.setButtonTintList(android.content.res.ColorStateList.valueOf(Ui.MINT)); b.setMinHeight(d(48)); return b;
    }
    private void addKey(LinearLayout root,String name,String id,String model) {
        root.addView(Ui.title(this,name+" API Key",17),Ui.full(this,20));
        root.addView(Ui.text(this,model,12,Ui.MUTED),Ui.full(this,4));
        TextView status=Ui.text(this,prefs.hasKey(id)?"已加密保存 · 输入新凭据可替换":"尚未配置",13,Ui.MINT);
        root.addView(status,Ui.full(this,8));
        EditText input=new EditText(this); input.setSingleLine(true); input.setTextSize(15);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        input.setHint("在此粘贴凭据"); input.setTextColor(Ui.TEXT); input.setHintTextColor(Ui.MUTED);
        input.setSaveEnabled(false);
        if(Build.VERSION.SDK_INT>=26) input.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        root.addView(input,Ui.full(this,4));
        LinearLayout buttons=new LinearLayout(this);
        Button save=Ui.button(this,"保存凭据",true),clear=Ui.button(this,"删除",false);
        LinearLayout.LayoutParams a=new LinearLayout.LayoutParams(0,d(48),1); a.rightMargin=d(8);
        buttons.addView(save,a); buttons.addView(clear,new LinearLayout.LayoutParams(d(80),d(48))); root.addView(buttons,Ui.full(this,8));
        testButton=Ui.button(this,"测试连接（不录音）",false); root.addView(testButton,Ui.full(this,10));
        testStatus=Ui.text(this,"未测试 · 验证凭据与模型会话，不验证翻译质量",13,Ui.MUTED);
        root.addView(testStatus,Ui.full(this,6)); testButton.setOnClickListener(v -> requestConnectionTest(input));
        input.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Ui.MUTED));
        input.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
            public void onTextChanged(CharSequence s,int start,int before,int count) { cancelProbe("凭据输入已变更，请重新测试"); }
            public void afterTextChanged(android.text.Editable s) {}
        });
        save.setOnClickListener(v -> {
            String key=input.getText().toString().trim();
            if(key.isEmpty()) { input.setError("请输入凭据；留空不会清除已保存的 Key"); return; }
            if(!key.matches("[\\x21-\\x7E]+")) { input.setError("凭据不应包含空白或非 ASCII 字符"); return; }
            if("qwen".equals(id) && key.startsWith("sk-sp-")) { input.setError("Token Plan Key 不能用于此按量实时翻译端点"); return; }
            try { prefs.saveKey(id,key); input.setText(""); status.setText("已加密保存 · 连接时验证权限"); }
            catch(Exception e) { new AlertDialog.Builder(this).setTitle("无法安全保存").setMessage("设备密钥库不可用或存储失败。为保护凭据，不会降级为明文保存。").setPositiveButton("知道了",null).show(); }
        });
        clear.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle("删除 "+name+" 凭据？")
            .setMessage("只删除本机保存的凭据，不会撤销服务商账户中的 Key。")
            .setNegativeButton("取消",null).setPositiveButton("删除",(dialog,which) -> {
                cancelProbe("凭据已删除或变更，请重新测试");
                boolean deleted=prefs.deleteKey(id); input.setText("");
                status.setText(deleted?"尚未配置":"删除未能写入磁盘，请重试或在系统中清除应用数据");
            }).show());
    }
}
