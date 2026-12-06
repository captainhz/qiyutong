package com.babeltower.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.security.KeyStore;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Keys never leave the device except in TLS authentication to the selected provider. */
public final class Preferences {
    private static final String ALIAS = "babeltower.api-keys.v1";
    private final SharedPreferences prefs;
    private final int defaultFont;
    public Preferences(Context context) {
        prefs = context.getSharedPreferences("babeltower", Context.MODE_PRIVATE);
        defaultFont=context.getResources().getConfiguration().smallestScreenWidthDp>=600?30:23;
    }
    public String provider() { return prefs.getString("provider", "qwen"); }
    public boolean inkMode() { return prefs.getBoolean("ink_mode",true); }
    public void inkMode(boolean value) { prefs.edit().putBoolean("ink_mode",value).apply(); }
    public boolean chineseFirst() { return prefs.getBoolean("chinese_first",true); }
    public void chineseFirst(boolean value) { prefs.edit().putBoolean("chinese_first",value).apply(); }
    public void provider(String value) { prefs.edit().putString("provider", value).apply(); }
    public String qwenEndpoint() { return prefs.getString("qwen_endpoint", "beijing"); }
    public void qwenEndpoint(String value) { prefs.edit().putString("qwen_endpoint",value).apply(); }
    public String sourceLanguage() { return prefs.getString("doubao_source", "en"); }
    public void sourceLanguage(String value) { prefs.edit().putString("doubao_source",value).apply(); }
    public boolean englishClassroom() { return prefs.getBoolean("english_classroom",true); }
    public void englishClassroom(boolean value) { prefs.edit().putBoolean("english_classroom",value).apply(); }
    EngineConfig engineConfig() { return new EngineConfig(provider(),qwenEndpoint(),sourceLanguage(),englishClassroom()); }
    public int fontSize() { return Math.min(36,Math.max(18,prefs.getInt("font",defaultFont))); }
    public void fontSize(int value) { prefs.edit().putInt("font", value).apply(); }
    String credentialId(String provider) { return "qwen".equals(provider)?"qwen."+qwenEndpoint():provider; }
    public boolean consent() { return prefs.getBoolean("consent.v3."+credentialId(provider()), false); }
    public void consent(boolean value) { prefs.edit().putBoolean("consent.v3."+credentialId(provider()), value).apply(); }
    public boolean hasKey(String provider) { return prefs.contains("key." + credentialId(provider)); }
    public boolean deleteKey(String provider) {
        synchronized (prefs) { return prefs.edit().remove("key." + credentialId(provider)).commit(); }
    }
    private SecretKey secret() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (!store.containsAlias(ALIAS)) {
            KeyGenerator gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
            gen.init(new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
            gen.generateKey();
        }
        return (SecretKey) store.getKey(ALIAS, null);
    }
    private String encrypt(byte[] key) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, secret());
        return Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP) + ":"
            + Base64.encodeToString(cipher.doFinal(key), Base64.NO_WRAP);
    }

    public void saveKey(String provider, String key) throws Exception {
        byte[] bytes = key.trim().getBytes(StandardCharsets.UTF_8);
        try {
            synchronized (prefs) { saveEncrypted("key." + credentialId(provider), encrypt(bytes), null, null); }
        } finally { Arrays.fill(bytes, (byte) 0); }
    }

    void importUsbKeys(byte[] beijing, byte[] doubao) throws Exception {
        synchronized (prefs) {
            // Prepare both ciphertexts before changing either slot.
            String qwen = beijing.length == 0 ? null : encrypt(beijing);
            String ast = doubao.length == 0 ? null : encrypt(doubao);
            saveEncrypted("key.qwen.beijing", qwen, "key.doubao", ast);
        }
    }

    private void saveEncrypted(String firstSlot, String first, String secondSlot, String second) {
        SharedPreferences.Editor edit = prefs.edit();
        SharedPreferences.Editor restore = prefs.edit();
        if (first != null) {
            edit.putString(firstSlot, first);
            restore.putString(firstSlot, prefs.getString(firstSlot, null));
        }
        if (second != null) {
            edit.putString(secondSlot, second);
            restore.putString(secondSlot, prefs.getString(secondSlot, null));
        }
        if (!edit.commit()) {
            // A failed SharedPreferences commit can still publish changes to its in-memory map.
            restore.commit();
            throw new IllegalStateException("密钥保存失败");
        }
    }

    public String key(String provider) throws Exception {
        synchronized (prefs) { return readKey(provider); }
    }

    private String readKey(String provider) throws Exception {
        String value = prefs.getString("key." + credentialId(provider), "");
        if (value.isEmpty()) return "";
        String[] parts = value.split(":", 2);
        if (parts.length != 2) throw new IllegalStateException("密钥数据损坏");
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, secret(), new GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP)));
        return new String(cipher.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)), "UTF-8");
    }
}
