package com.socialapp.core.security;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.provider.Settings;

import androidx.annotation.NonNull;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;

public class DeviceIdProvider {

    private static final String PREF_NAME = "SocialAppDevice";
    private static final String KEY_DEVICE_ID = "encrypted_device_id";

    private final Context applicationContext;
    private final SharedPreferences prefs;
    private final KeystoreHelper keystoreHelper;
    private volatile String cachedDeviceId;

    public DeviceIdProvider(@NonNull Context context, @NonNull KeystoreHelper keystoreHelper) {
        this.applicationContext = context.getApplicationContext();
        this.prefs = this.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        this.keystoreHelper = keystoreHelper;
    }

    @NonNull
    public synchronized String getDeviceId() {
        if (cachedDeviceId != null && !cachedDeviceId.isEmpty()) {
            return cachedDeviceId;
        }

        String persisted = prefs.getString(KEY_DEVICE_ID, null);
        if (persisted != null && !persisted.trim().isEmpty()) {
            String decrypted = keystoreHelper.decrypt(persisted);
            if (decrypted != null && !decrypted.trim().isEmpty()) {
                cachedDeviceId = decrypted.trim();
                return cachedDeviceId;
            }
        }

        String generated = generateStableDeviceId();
        cachedDeviceId = generated;

        String encrypted = keystoreHelper.encrypt(generated);
        if (encrypted != null) {
            prefs.edit().putString(KEY_DEVICE_ID, encrypted).apply();
        }

        return generated;
    }

    @NonNull
    public String getDeviceName() {
        String manufacturer = Build.MANUFACTURER != null ? Build.MANUFACTURER.trim() : "";
        String model = Build.MODEL != null ? Build.MODEL.trim() : "";
        String combined = (manufacturer + " " + model).trim();
        if (combined.isEmpty()) {
            combined = "Android Device";
        }
        return combined.length() > 255 ? combined.substring(0, 255) : combined;
    }

    @SuppressLint("HardwareIds")
    @NonNull
    private String generateStableDeviceId() {
        String androidId = null;
        try {
            androidId = Settings.Secure.getString(
                    applicationContext.getContentResolver(),
                    Settings.Secure.ANDROID_ID
            );
        } catch (Exception ignored) {
        }

        if (androidId == null || androidId.trim().isEmpty() || "9774d56d682e549c".equalsIgnoreCase(androidId)) {
            androidId = UUID.randomUUID().toString();
        }

        String raw = androidId + "|" + Build.BOARD + "|" + Build.BRAND + "|" + Build.MODEL + "|" + Build.DEVICE;
        return sha256Hex(raw);
    }

    @NonNull
    private static String sha256Hex(@NonNull String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                hex.append(String.format("%02x", b & 0xff));
            }
            return hex.toString();
        } catch (Exception e) {
            return UUID.randomUUID().toString().replace("-", "");
        }
    }
}
