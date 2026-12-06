package com.babeltower.app;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.view.View;
import android.widget.ScrollView;
import android.widget.TextView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import java.lang.reflect.Field;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28, qualifiers="w320dp-h480dp-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
public class ActivityTest {
    private static void dump(View v,int depth) {
        System.out.println(depth+" "+v.getClass().getSimpleName()+" "+v.getWidth()+"x"+v.getHeight()
            +(v instanceof TextView ? " text="+((TextView)v).getText() : ""));
        if(v instanceof android.view.ViewGroup) {
            android.view.ViewGroup group=(android.view.ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++) dump(group.getChildAt(i),depth+1);
        }
    }
    private static Object field(Object o,String name) throws Exception {
        Field f=o.getClass().getDeclaredField(name); f.setAccessible(true); return f.get(o);
    }
    @Test public void mainRendersBothCaptionPanelsOnSmallScreen() throws Exception {
        try(ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity a=controller.get(); View decor=a.getWindow().getDecorView();
            decor.measure(View.MeasureSpec.makeMeasureSpec(320,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(408,View.MeasureSpec.EXACTLY));
            decor.layout(0,0,320,408);
            ScrollView source=(ScrollView)field(a,"sourceScroll"), target=(ScrollView)field(a,"targetScroll");
            if(source.getHeight()<60) dump(decor,0);
            assertTrue("Original captions must have readable space: "+source.getHeight(),source.getHeight()>=60);
            assertTrue("Translated captions must have readable space: "+target.getHeight(),target.getHeight()>=60);
            assertTrue(((TextView)field(a,"sourceText")).getText().toString().contains("等待"));
            assertEquals("开始聆听",((TextView)field(a,"start")).getText().toString());
        }
    }
    @Test public void clearLabelFitsAtLargeSystemFontAndDoesNotUseSubtitleSize() throws Exception {
        org.robolectric.RuntimeEnvironment.setFontScale(1.6f);
        try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity a=c.get();
            new Preferences(a).fontSize(36);
            sampleCaptions(a);
            measureTranscript(a.getWindow().getDecorView());
            TextView clear=(TextView)field(a,"clear");
            assertEquals("清除字幕",clear.getText().toString());
            assertEquals(1,clear.getLineCount());
            TextView start=(TextView)field(a,"start");
            assertSame(clear.getParent(),start.getParent());
            assertEquals(clear.getTop(),start.getTop());
            assertEquals(clear.getHeight(),start.getHeight());
            assertEquals(clear.getWidth()*2,start.getWidth(),2);
            assertTrue(start.getLeft()-clear.getRight()>=Ui.dp(a,12));
            assertTrue(clear.getPaint().measureText(clear.getText().toString())<=
                clear.getWidth()-clear.getCompoundPaddingLeft()-clear.getCompoundPaddingRight());
            assertTrue(clear.getLayout().getHeight()<=
                clear.getHeight()-clear.getCompoundPaddingTop()-clear.getCompoundPaddingBottom());
            preview(a,"main-large-font.png",320,640);
        }
    }
    @Test public void shortLandscapeUsesScrollingFallbackInsteadOfZeroHeightCaptions() throws Exception {
        try(ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity a=controller.get(); View decor=a.getWindow().getDecorView();
            decor.measure(View.MeasureSpec.makeMeasureSpec(480,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(248,View.MeasureSpec.EXACTLY));
            decor.layout(0,0,480,248);
            assertTrue(((ScrollView)field(a,"sourceScroll")).getHeight()>=60);
            assertTrue(((ScrollView)field(a,"targetScroll")).getHeight()>=60);
        }
    }
    @Test public void longTranscriptsCannotExpandPanelsOrPushAwayControls() throws Exception {
        try(ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity a=controller.get(); View decor=a.getWindow().getDecorView();
            int w=View.MeasureSpec.makeMeasureSpec(320,View.MeasureSpec.EXACTLY);
            int h=View.MeasureSpec.makeMeasureSpec(408,View.MeasureSpec.EXACTLY);
            decor.measure(w,h); decor.layout(0,0,320,408);
            ScrollView source=(ScrollView)field(a,"sourceScroll"), target=(ScrollView)field(a,"targetScroll");
            int beforeSource=source.getHeight(),beforeTarget=target.getHeight();
            StringBuilder many=new StringBuilder(); for(int i=0;i<1000;i++) many.append("Hello 世界。 ");
            ((TextView)field(a,"sourceText")).setText(many);
            ((TextView)field(a,"targetText")).setText(many);
            decor.measure(w,h); decor.layout(0,0,320,408);
            assertEquals(beforeSource,source.getHeight()); assertEquals(beforeTarget,target.getHeight());
        }
    }
    @Test public void followsAfterLayoutAndKeepsReviewPositionWhenTextAppends() throws Exception {
        try(ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity a=controller.get();
            assertEquals(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,
                a.getPackageManager().getActivityInfo(a.getComponentName(),0).screenOrientation);
            View decor=a.getWindow().getDecorView();
            ScrollView panel=(ScrollView)field(a,"targetScroll"), original=(ScrollView)field(a,"sourceScroll");
            android.widget.CheckBox follow=(android.widget.CheckBox)field(a,"follow");
            TextView chinese=(TextView)field(a,"targetText"), english=(TextView)field(a,"sourceText");
            int basePadding=Ui.dp(a,3);
            assertEquals(basePadding+2*chinese.getLineHeight(),chinese.getPaddingBottom());
            assertEquals(basePadding+2*english.getLineHeight(),english.getPaddingBottom());
            String longText=new String(new char[100]).replace("\0","一条翻译示例。\n");
            String longEnglish=new String(new char[100]).replace("\0","An English subtitle.\n");
            a.snapshot(false,"第一行");
            a.snapshot(true,"First line");
            paintSubtitles(decor);
            assertEquals(0,original.getScrollY());
            assertEquals(0,panel.getScrollY());

            ((View)field(a,"swap")).performClick();
            a.snapshot(false,longText);
            a.snapshot(true,longEnglish);
            paintSubtitles(decor);
            assertAtLatest(panel);
            assertAtLatest(original);
            assertFalse(original.requestChildRectangleOnScreen(english,new android.graphics.Rect(0,0,10,20),true));
            assertAtLatest(original);

            follow.setChecked(false);
            panel.scrollTo(0,100);
            original.scrollTo(0,90);
            a.caption(false,"新字幕\n最后一条");
            a.caption(true,"Another subtitle.\nLast line.");
            paintSubtitles(decor);
            assertEquals(100,panel.getScrollY());
            assertEquals(90,original.getScrollY());
            follow.setChecked(true);
            assertAtLatest(panel);
            assertAtLatest(original);

            a.caption(false,"\n新的末行");
            a.caption(true,"\nNew last line.");
            paintSubtitles(decor);
            assertAtLatest(panel);
            assertAtLatest(original);

            ((View)field(a,"clear")).performClick();
            measureTranscript(decor);
            assertEquals(0,panel.getScrollY());
            assertEquals("异语入耳，中文随声",((TextView)field(a,"targetText")).getText().toString());
        }
    }

    @Test public void touchingEitherCaptionPanelLinksReviewScrollAfterSwapping() throws Exception {
        org.robolectric.android.controller.ServiceController<TranslationService> serviceController=bindTranslationService();
        try (ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity=controller.get();
            View decor=activity.getWindow().getDecorView();
            TranslationService service=serviceController.get();
            TranscriptSession transcript=new TranscriptSession("豆包");
            Field review=TranslationService.class.getDeclaredField("reviewTranscript");
            review.setAccessible(true); review.set(service,transcript);
            StringBuilder source=new StringBuilder(),target=new StringBuilder();
            for(int i=0;i<30;i++) {
                String english="English lesson number "+i+". Please read the following example carefully.";
                String chinese="第"+i+"课。请仔细阅读例句。";
                transcript.alignment.update(true,"s"+i,english,null,i*100,(i+1)*100);
                transcript.alignment.update(false,"t"+i,chinese,null,i*100,(i+1)*100);
                if(i>0) {source.append('\n');target.append('\n');}
                source.append(english);target.append(chinese);
            }
            service.snapshot(true,source.toString());service.snapshot(false,target.toString());
            paintSubtitles(decor);
            ((View)field(activity,"swap")).performClick();paintSubtitles(decor);
            android.widget.CheckBox follow=(android.widget.CheckBox)field(activity,"follow");
            follow.setChecked(false);
            ScrollView english=(ScrollView)field(activity,"sourceScroll"),chinese=(ScrollView)field(activity,"targetScroll");
            TextView englishText=(TextView)field(activity,"sourceText"),chineseText=(TextView)field(activity,"targetText");
            android.view.MotionEvent touch=android.view.MotionEvent.obtain(0,0,android.view.MotionEvent.ACTION_DOWN,10,30,0);
            english.dispatchTouchEvent(touch);touch.recycle();
            int englishOffset=source.indexOf("English lesson number 10.");
            int englishLine=englishText.getLayout().getLineForOffset(englishOffset);
            english.scrollTo(0,englishText.getLayout().getLineTop(englishLine)+englishText.getPaddingTop());
            int chineseLine=chineseText.getLayout().getLineForOffset(target.indexOf("第10课。"));
            assertEquals(chineseText.getLayout().getLineTop(chineseLine)+chineseText.getPaddingTop(),chinese.getScrollY());
            touch=android.view.MotionEvent.obtain(0,0,android.view.MotionEvent.ACTION_DOWN,10,30,0);
            chinese.dispatchTouchEvent(touch);touch.recycle();
            chineseLine=chineseText.getLayout().getLineForOffset(target.indexOf("第15课。"));
            chinese.scrollTo(0,chineseText.getLayout().getLineTop(chineseLine)+chineseText.getPaddingTop());
            englishLine=englishText.getLayout().getLineForOffset(source.indexOf("English lesson number 15."));
            assertEquals(englishText.getLayout().getLineTop(englishLine)+englishText.getPaddingTop(),english.getScrollY());
            follow.setChecked(true);assertAtLatest(english);assertAtLatest(chinese);
        } finally { serviceController.destroy(); }
    }

    private static void paintSubtitles(View decor) {
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(350));
        measureTranscript(decor);
    }

    private static void assertAtLatest(ScrollView panel) {
        int bottom=panel.getChildAt(0).getHeight()-panel.getHeight();
        assertTrue(bottom>0);
        assertEquals(bottom,panel.getScrollY());
    }

    private static void measureTranscript(View decor) {
        decor.measure(View.MeasureSpec.makeMeasureSpec(320,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(520,View.MeasureSpec.EXACTLY));
        decor.layout(0,0,320,520);
    }


    @Test public void swappingCaptionPanelsPreservesTextAndPersistsOrder() throws Exception {
        try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity a=c.get();sampleCaptions(a);measureTranscript(a.getWindow().getDecorView());
            View chinese=(View)field(a,"chinesePanel"),english=(View)field(a,"englishPanel");
            assertTrue(chinese.getTop()<english.getTop());
            ((View)field(a,"swap")).performClick();measureTranscript(a.getWindow().getDecorView());
            assertTrue(english.getTop()<chinese.getTop());
            assertEquals(chinese.getHeight(),english.getHeight(),2);
            assertFalse(new Preferences(a).chineseFirst());
            assertTrue(((TextView)field(a,"targetText")).getText().toString().contains("早上好"));
            assertTrue(((TextView)field(a,"sourceText")).getText().toString().contains("Good morning"));
            preview(a,"main-swapped.png",360,640);
        }
        try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity a=c.get();measureTranscript(a.getWindow().getDecorView());
            assertTrue(((View)field(a,"englishPanel")).getTop()<((View)field(a,"chinesePanel")).getTop());
        }
    }

    @Test public void attachedServiceKeepsUpdatingBothPanelsAcrossRepeatedSwaps() throws Exception {
        org.robolectric.android.controller.ServiceController<TranslationService> serviceController=bindTranslationService();
        try (ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity=controller.get();
            View decor=activity.getWindow().getDecorView();
            paintSubtitles(decor);
            TranslationService service=serviceController.get();
            assertSame(service,field(activity,"session"));
            RealtimeTranslator translator=(RealtimeTranslator)field(service,"translator");
            Field state=RealtimeTranslator.class.getDeclaredField("state");
            state.setAccessible(true);
            state.set(translator,RealtimeTranslator.State.LISTENING);
            service.state(RealtimeTranslator.State.LISTENING,"正在聆听");
            TextView chinese=(TextView)field(activity,"targetText");
            TextView english=(TextView)field(activity,"sourceText");
            ScrollView chineseScroll=(ScrollView)field(activity,"targetScroll");
            ScrollView englishScroll=(ScrollView)field(activity,"sourceScroll");
            View swap=(View)field(activity,"swap");
            int[] detachments={0};
            View.OnAttachStateChangeListener attachment=new View.OnAttachStateChangeListener() {
                @Override public void onViewAttachedToWindow(View view) {}
                @Override public void onViewDetachedFromWindow(View view) { detachments[0]++; }
            };
            chinese.addOnAttachStateChangeListener(attachment);
            english.addOnAttachStateChangeListener(attachment);
            String longChinese=new String(new char[40]).replace("\0","前面的译文。\n");
            String longEnglish=new String(new char[40]).replace("\0","An earlier subtitle.\n");
            for(int i=0;i<3;i++) {
                swap.performClick();
                service.snapshot(false,longChinese+"This is an untranslated sentence.\n请用 API 完成第"+i+"步。 Keep going.");
                service.snapshot(true,longEnglish+"Please use the API. Step "+i);
                paintSubtitles(decor);
                assertTrue(chinese.getText().toString().endsWith("请用 API 完成第"+i+"步。"));
                assertFalse(chinese.getText().toString().contains("untranslated"));
                assertTrue(english.getText().toString().endsWith("Step "+i));
                assertAtLatest(chineseScroll);
                assertAtLatest(englishScroll);
            }
            assertEquals(0,detachments[0]);
        } finally {
            serviceController.destroy();
        }
    }

    @Test public void settingsOpensWithoutConfiguredKeys() {
        try(ActivityController<SettingsActivity> controller=Robolectric.buildActivity(SettingsActivity.class).setup()) {
            assertNotNull(controller.get().findViewById(android.R.id.content));
            assertFalse(new Preferences(controller.get()).hasKey("openai"));
        }
    }
    @Test @Config(sdk=23)
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.LEGACY)
    public void settingsAndMainLoadOnMinimumAndroidVersion() {
        try(ActivityController<SettingsActivity> settings=Robolectric.buildActivity(SettingsActivity.class).setup();
            ActivityController<MainActivity> main=Robolectric.buildActivity(MainActivity.class).setup()) {
            assertNotNull(settings.get()); assertNotNull(main.get());
        }
    }
    @Test @Config(sdk=35) public void modernAndroidInsetsDoNotCrashEitherScreen() {
        try(ActivityController<MainActivity> main=Robolectric.buildActivity(MainActivity.class).setup();
            ActivityController<SettingsActivity> settings=Robolectric.buildActivity(SettingsActivity.class).setup()) {
            assertNotNull(main.get());
            assertTrue((settings.get().getWindow().getAttributes().flags
                & android.view.WindowManager.LayoutParams.FLAG_SECURE)!=0);
        }
    }
    @Test public void settingsContainsFourSelectableModels() {
        try(ActivityController<SettingsActivity> controller=Robolectric.buildActivity(SettingsActivity.class).setup()) {
            SettingsActivity a=controller.get();
            assertEquals("千问 3.8 LiveTranslate",((TextView)a.findViewById(101)).getText().toString());
            assertEquals("豆包同声传译 2.0",((TextView)a.findViewById(102)).getText().toString());
            assertEquals("OpenAI · Realtime Translate",((TextView)a.findViewById(103)).getText().toString());
            assertEquals("Google · Gemini Live Translate",((TextView)a.findViewById(104)).getText().toString());
            a.findViewById(101).performClick(); assertEquals("qwen",new Preferences(a).provider());
            a.findViewById(102).performClick(); assertEquals("doubao",new Preferences(a).provider());
            assertEquals("en",new Preferences(a).sourceLanguage());
        }
    }
    @Test public void uninstallRequiresConfirmationAndTargetsOnlyOwnPackage() throws Exception {
        try(ActivityController<SettingsActivity> controller=Robolectric.buildActivity(SettingsActivity.class).setup()) {
            SettingsActivity a=controller.get();
            java.lang.reflect.Method confirm=SettingsActivity.class.getDeclaredMethod("confirmUninstall"); confirm.setAccessible(true); confirm.invoke(a);
            assertNull(org.robolectric.Shadows.shadowOf(a).getNextStartedActivity());
            android.app.AlertDialog dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
            dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick();
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            android.content.Intent intent=org.robolectric.Shadows.shadowOf(a).getNextStartedActivity();
            assertEquals(android.content.Intent.ACTION_DELETE,intent.getAction());
            assertEquals("package:com.babeltower.app",intent.getDataString());
        }
    }
    @Test public void cancellingUninstallDoesNotLaunchAnything() throws Exception {
        try(ActivityController<SettingsActivity> controller=Robolectric.buildActivity(SettingsActivity.class).setup()) {
            SettingsActivity a=controller.get();
            java.lang.reflect.Method confirm=SettingsActivity.class.getDeclaredMethod("confirmUninstall"); confirm.setAccessible(true); confirm.invoke(a);
            org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog().getButton(android.content.DialogInterface.BUTTON_NEGATIVE).performClick();
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            assertNull(org.robolectric.Shadows.shadowOf(a).getNextStartedActivity());
        }
    }
    @Test public void renamedAppKeepsItsUpgradeIdentity() {
        try(ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup()) {
            assertEquals("com.babeltower.app",controller.get().getPackageName());
            assertEquals("祺语通",controller.get().getString(R.string.app_name));
        }
    }
    @Test public void finalizedSnapshotsReplaceRatherThanDuplicateCaptions() throws Exception {
        try(ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity a=controller.get(); a.snapshot(true,"Hello"); a.snapshot(true,"Hello world.");
            a.snapshot(false,"你好"); a.snapshot(false,"你好，世界。");
            assertEquals("Hello world.",((CaptionBuffer)field(a,"source")).value());
            assertEquals("你好，世界。",((CaptionBuffer)field(a,"target")).value());
        }
    }
    @Test public void audioConsentIsSeparateForEachProvider() {
        try(ActivityController<SettingsActivity> controller=Robolectric.buildActivity(SettingsActivity.class).setup()) {
            Preferences p=new Preferences(controller.get()); p.provider("openai"); p.consent(true);
            p.provider("qwen"); assertFalse(p.consent()); p.consent(true);
            p.provider("doubao"); assertFalse(p.consent());
            p.provider("openai"); assertTrue(p.consent());
        }
    }
    @Test public void qwenRegionsNeverReuseOtherPlatformsSavedCredentialOrConsent() {
        try(ActivityController<SettingsActivity> controller=Robolectric.buildActivity(SettingsActivity.class).setup()) {
            SettingsActivity a=controller.get(); Preferences p=new Preferences(a); p.provider("qwen"); p.qwenEndpoint("beijing");
            a.getSharedPreferences("babeltower",Context.MODE_PRIVATE).edit().putString("key.qwen.beijing","test-placeholder-not-a-key").commit();
            p.consent(true); assertTrue(p.hasKey("qwen"));
            p.qwenEndpoint("qianwen"); assertFalse(p.hasKey("qwen")); assertFalse(p.consent());
            p.qwenEndpoint("singapore"); assertFalse(p.hasKey("qwen"));
            p.qwenEndpoint("beijing"); assertTrue(p.hasKey("qwen")); assertTrue(p.consent());
        }
    }
    @Test public void replacingQwenCredentialPanelDoesNotRestoreStaleSpinnerSelection() throws Exception {
        try(ActivityController<SettingsActivity> controller=Robolectric.buildActivity(SettingsActivity.class).setup()) {
            SettingsActivity a=controller.get(); a.findViewById(101).performClick();
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            android.view.ViewGroup area=(android.view.ViewGroup)field(a,"credentialArea");
            ((android.widget.Spinner)area.getChildAt(1)).setSelection(2);
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            assertEquals("qianwen",new Preferences(a).qwenEndpoint());
            assertEquals(2,((android.widget.Spinner)area.getChildAt(1)).getSelectedItemPosition());
        }
    }
    private static void assertChineseFirst(MainActivity a,int width,int height) throws Exception {
        View decor=a.getWindow().getDecorView();
        decor.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));
        decor.layout(0,0,width,height);
        View target=(View)((ScrollView)field(a,"targetScroll")).getParent();
        View source=(View)((ScrollView)field(a,"sourceScroll")).getParent();
        assertTrue("Chinese must precede original",target.getTop()<source.getTop());
        assertEquals("Caption panels share the available space equally",source.getHeight(),target.getHeight(),2.0);
        View stop=(View)field(a,"start"); int[] position=new int[2]; stop.getLocationOnScreen(position);
        assertTrue("Stop remains in the window",position[1]+stop.getHeight()<=height);
    }
    @Test public void equalCaptionPanelsKeepStopVisibleOnSmallAndShortScreens() throws Exception {
        try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup()) {
            assertChineseFirst(c.get(),320,408); assertChineseFirst(c.get(),480,248);
        }
    }
    @Test @Config(qualifiers="w960dp-h1280dp-xhdpi") public void tabletPhysicalRasterDoesNotAssumePanelPpiIsDensity() throws Exception {
        try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup()) {
            assertChineseFirst(c.get(),1920,2560);
            assertEquals(30,new Preferences(c.get()).fontSize());
            String info=DeviceInfo.describe(c.get()); assertTrue(info.contains("逻辑 densityDpi")); assertTrue(info.contains("不等于"));
            sampleCaptions(c.get());
            preview(c.get(),"main-tablet-1920x2560.png",1920,2560);
        }
    }
    @Test @Config(qualifiers="w1280dp-h1706dp-hdpi") public void tabletAlsoWorksWithDifferentLogicalDensity() throws Exception {
        try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup()) { assertChineseFirst(c.get(),1920,2560); }
    }
    @Test public void freshInstallPrefersQwenButPreservesSavedProviderOnUpgrade() {
        try(ActivityController<SettingsActivity> c=Robolectric.buildActivity(SettingsActivity.class).setup()) {
            Preferences p=new Preferences(c.get()); assertEquals("qwen",p.provider());
            p.provider("gemini"); assertEquals("gemini",new Preferences(c.get()).provider());
        }
    }
    @Test public void connectionTestRequiresKeyAndNeverAutomaticallyStarts() throws Exception {
        try(ActivityController<SettingsActivity> c=Robolectric.buildActivity(SettingsActivity.class).setup()) {
            SettingsActivity a=c.get(); ConnectionProbe p=(ConnectionProbe)field(a,"probe"); assertFalse(p.active());
            ((View)field(a,"testButton")).performClick();
            assertTrue(((TextView)field(a,"testStatus")).getText().toString().contains("先输入")); assertFalse(p.active());
        }
    }
    @Test public void connectionTestAsksBeforeSendingUnsavedCredential() throws Exception {
        try(ActivityController<SettingsActivity> c=Robolectric.buildActivity(SettingsActivity.class).setup()) {
            SettingsActivity a=c.get(); android.widget.EditText input=findInput((android.view.ViewGroup)field(a,"credentialArea"));
            assertNotNull(input); input.setText("offline-test-not-real"); ((View)field(a,"testButton")).performClick();
            android.app.AlertDialog dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog(); assertNotNull(dialog);
            String message=org.robolectric.Shadows.shadowOf(dialog).getMessage().toString();
            assertTrue(message.contains("可能")); assertTrue(message.contains("不会自动保存")); assertFalse(message.contains("offline-test-not-real"));
            assertFalse(((ConnectionProbe)field(a,"probe")).active());
            dialog.getButton(android.content.DialogInterface.BUTTON_NEGATIVE).performClick();
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            assertFalse(((ConnectionProbe)field(a,"probe")).active());
        }
    }
    @Test public void leavingSettingsDismissesUnconfirmedNetworkTest() throws Exception {
        try(ActivityController<SettingsActivity> c=Robolectric.buildActivity(SettingsActivity.class).setup()) {
            SettingsActivity a=c.get(); findInput((android.view.ViewGroup)field(a,"credentialArea")).setText("offline-placeholder");
            ((View)field(a,"testButton")).performClick();
            android.app.AlertDialog dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog(); assertTrue(dialog.isShowing());
            c.pause(); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            assertFalse(dialog.isShowing()); assertFalse(((ConnectionProbe)field(a,"probe")).active());
        }
    }
    private static android.widget.EditText findInput(android.view.ViewGroup group) {
        for(int i=0;i<group.getChildCount();i++) {
            View v=group.getChildAt(i); if(v instanceof android.widget.EditText) return (android.widget.EditText)v;
            if(v instanceof android.view.ViewGroup) { android.widget.EditText found=findInput((android.view.ViewGroup)v); if(found!=null) return found; }
        }
        return null;
    }
    @Test public void inkModeDefaultsToHighContrastAndDarkModeRemainsOptional() {
        try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup()) {
            assertTrue(new Preferences(c.get()).inkMode()); assertEquals(android.graphics.Color.WHITE,Ui.BG);
            new Preferences(c.get()).inkMode(false); Ui.configure(c.get()); assertEquals(android.graphics.Color.rgb(16,23,25),Ui.BG);
        }
    }
    private static void preview(Activity activity,String name) throws Exception { preview(activity,name,360,640); }
    private static void preview(Activity activity,String name,int width,int height) throws Exception {
        View decor=activity.getWindow().getDecorView();
        decor.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));
        decor.layout(0,0,width,height);
        for(int id=101;id<=104;id++) { View option=activity.findViewById(id); if(option!=null) option.jumpDrawablesToCurrentState(); }
        android.graphics.Bitmap bitmap=android.graphics.Bitmap.createBitmap(width,height,android.graphics.Bitmap.Config.ARGB_8888);
        decor.draw(new android.graphics.Canvas(bitmap));
        java.io.File dir=new java.io.File(System.getProperty("babel.previewDir"));
        assertTrue(dir.isDirectory() || dir.mkdirs());
        try(java.io.FileOutputStream out=new java.io.FileOutputStream(new java.io.File(dir,name))) {
            assertTrue(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out));
        }
        bitmap.recycle();
    }
    private static void sampleCaptions(MainActivity activity) {
        activity.snapshot(true,"Good morning. The next train leaves in ten minutes.");
        activity.snapshot(false,"早上好。下一班列车将在十分钟后发车。");
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400));
    }

    @Test @Config(qualifiers="w360dp-h640dp-mdpi") public void rendersNativePreviewsWithoutKeysOrNetwork() throws Exception {
        try(ActivityController<MainActivity> main=Robolectric.buildActivity(MainActivity.class).setup()) {
            sampleCaptions(main.get());
            assertEquals("开始聆听",((TextView)field(main.get(),"start")).getText().toString());
            preview(main.get(),"main-demo.png");
        }
        try(ActivityController<SettingsActivity> settings=Robolectric.buildActivity(SettingsActivity.class).setup()) {
            preview(settings.get(),"settings-empty.png");
            settings.get().findViewById(101).performClick(); preview(settings.get(),"settings-qwen.png");
            settings.get().findViewById(102).performClick(); preview(settings.get(),"settings-doubao.png");
            android.view.ViewGroup content=settings.get().findViewById(android.R.id.content);
            ScrollView scroll=(ScrollView)content.getChildAt(0);
            int[] location=new int[2]; ((View)field(settings.get(),"testButton")).getLocationOnScreen(location);
            scroll.scrollTo(0,Math.max(0,location[1]-150)); preview(settings.get(),"settings-test.png");
            scroll.scrollTo(0,scroll.getChildAt(0).getHeight()); preview(settings.get(),"settings-uninstall.png");
        }
    }
    private static org.robolectric.android.controller.ServiceController<TranslationService> bindTranslationService() {
        org.robolectric.android.controller.ServiceController<TranslationService> controller=
            Robolectric.buildService(TranslationService.class).create();
        TranslationService service=controller.get();
        android.content.Intent intent=new android.content.Intent(service,TranslationService.class);
        org.robolectric.Shadows.shadowOf(org.robolectric.RuntimeEnvironment.getApplication())
            .setComponentNameAndServiceForBindServiceForIntent(intent,intent.getComponent(),service.onBind(intent));
        return controller;
    }

    @Test public void noKeysAreRequestedOrMicrophoneStartedOnLaunch() throws Exception {
        org.robolectric.android.controller.ServiceController<TranslationService> serviceController=bindTranslationService();
        try (ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup()) {
            TranslationService service=serviceController.get();
            assertSame(service,field(controller.get(),"session"));
            RealtimeTranslator translator=(RealtimeTranslator)field(service,"translator");
            assertNull(field(translator,"socket"));
            assertNull(field(translator,"mic"));
            assertNull(org.robolectric.Shadows.shadowOf(service).getLastForegroundNotification());
            controller.pause();
            assertFalse(service.active());
        } finally {
            serviceController.destroy();
        }
    }

    @Test @Config(sdk=33) public void screenOffStopsBackgroundSessionAndSavesBothLanguages() throws Exception {
        org.robolectric.android.controller.ServiceController<TranslationService> serviceController=bindTranslationService();
        try (ActivityController<MainActivity> activity=Robolectric.buildActivity(MainActivity.class).setup()) {
            TranslationService service=serviceController.get();
            assertSame(service,field(activity.get(),"session"));
            RealtimeTranslator translator=(RealtimeTranslator)field(service,"translator");
            Field state=RealtimeTranslator.class.getDeclaredField("state");
            state.setAccessible(true);
            state.set(translator,RealtimeTranslator.State.LISTENING);
            TranscriptSession transcript=new TranscriptSession("离线测试");
            Field record=TranslationService.class.getDeclaredField("transcript");
            record.setAccessible(true);
            record.set(service,transcript);
            activity.pause().stop();
            assertTrue(service.active());
            transcript.update(true,"1","Good morning.",true,true);
            transcript.update(false,"1","早上好。",true,true);
            service.snapshot(true,"Good morning.");
            service.snapshot(false,"早上好。");

            service.sendBroadcast(new android.content.Intent(android.content.Intent.ACTION_SCREEN_OFF));
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();

            assertFalse(service.active());
            TranscriptFiles files=new TranscriptFiles(service.getFilesDir());
            String saved=files.read(files.named(transcript.fileName));
            assertTrue(saved.contains("Good morning."));
            assertTrue(saved.contains("早上好。"));
            activity.restart().start().resume();
            assertTrue(((TextView)field(activity.get(),"status")).getText().toString().contains("字幕已保存"));
            assertEquals("早上好。",((TextView)field(activity.get(),"targetText")).getText().toString());
        } finally {
            serviceController.destroy();
        }
    }

}
