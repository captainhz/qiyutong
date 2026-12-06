package com.babeltower.app;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28)
public class UsbCredentialStorageTest {
    @Test public void aFailedBatchCommitRestoresBothCredentialSlots() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        SharedPreferences real = app.getSharedPreferences("usb-rollback-test", Context.MODE_PRIVATE);
        real.edit().putString("key.qwen.beijing", "old-beijing-ciphertext")
                .putString("key.doubao", "old-doubao-ciphertext")
                .putString("key.qwen.singapore", "old-singapore-ciphertext").commit();

        AtomicInteger commits = new AtomicInteger();
        SharedPreferences failing = (SharedPreferences) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[]{SharedPreferences.class}, (proxy, method, args) -> {
                    if (!method.getName().equals("edit")) return method.invoke(real, args);
                    SharedPreferences.Editor editor = real.edit();
                    return Proxy.newProxyInstance(getClass().getClassLoader(),
                            new Class<?>[]{SharedPreferences.Editor.class}, (receiver, operation, values) -> {
                                Object result = operation.invoke(editor, values);
                                // SharedPreferences can publish in-memory changes before reporting a disk failure.
                                if (operation.getName().equals("commit") && commits.incrementAndGet() == 1) return false;
                                return result == editor ? receiver : result;
                            });
                });
        Preferences preferences = new Preferences(new ContextWrapper(app) {
            @Override public SharedPreferences getSharedPreferences(String name, int mode) { return failing; }
        });

        Method save = Preferences.class.getDeclaredMethod("saveEncrypted", String.class, String.class,
                String.class, String.class);
        save.setAccessible(true);
        InvocationTargetException failure = assertThrows(InvocationTargetException.class, () ->
                save.invoke(preferences, "key.qwen.beijing", "new-beijing-ciphertext", "key.doubao", "new-doubao-ciphertext"));
        assertTrue(failure.getCause() instanceof IllegalStateException);
        assertEquals(2, commits.get());
        assertEquals("old-beijing-ciphertext", real.getString("key.qwen.beijing", null));
        assertEquals("old-doubao-ciphertext", real.getString("key.doubao", null));
        assertEquals("old-singapore-ciphertext", real.getString("key.qwen.singapore", null));
    }
}
