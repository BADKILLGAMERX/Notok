package com.example.vela;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

final class EncryptedConfigStore {
    private static final String KEY_ALIAS = "vale_wireguard_config";
    private static final String LEGACY_FILE_NAME = "wireguard-profile.enc";
    private static final String PROFILE_DIRECTORY = "wireguard-profiles";
    private static final String PROFILE_PREFIX = "profile_name_";
    private static final String SELECTED_PROFILE = "selected_profile";
    private static final int MAX_CONFIG_BYTES = 1024 * 1024;
    private final Context context;
    private final SharedPreferences metadata;

    EncryptedConfigStore(Context context) {
        this.context = context.getApplicationContext();
        metadata = this.context.getSharedPreferences("vale_vpn_profiles", Context.MODE_PRIVATE);
    }

    List<Profile> profiles() throws Exception {
        migrateLegacyProfile();
        ArrayList<Profile> result = new ArrayList<>();
        for (Map.Entry<String, ?> entry : metadata.getAll().entrySet()) {
            if (!entry.getKey().startsWith(PROFILE_PREFIX) || !(entry.getValue() instanceof String)) continue;
            String id = entry.getKey().substring(PROFILE_PREFIX.length());
            File file = profileFile(id);
            if (file.isFile()) result.add(new Profile(id, (String) entry.getValue()));
        }
        result.sort(Comparator.comparing(profile -> profile.name, String.CASE_INSENSITIVE_ORDER));
        return result;
    }

    String addProfile(String name, byte[] config) throws Exception {
        String label = name == null ? "" : name.trim();
        if (label.isEmpty() || label.length() > 64) {
            throw new IllegalArgumentException("VPN profile name must be between 1 and 64 characters");
        }
        if (config.length == 0 || config.length > MAX_CONFIG_BYTES) {
            throw new IllegalArgumentException("WireGuard configuration size is invalid");
        }
        String id = UUID.randomUUID().toString();
        File directory = profileDirectory();
        if (!directory.isDirectory() && !directory.mkdirs()) {
            throw new IllegalStateException("Could not create private VPN profile storage");
        }
        writeEncrypted(profileFile(id), config);
        SharedPreferences.Editor editor = metadata.edit().putString(PROFILE_PREFIX + id, label);
        if (metadata.getString(SELECTED_PROFILE, null) == null) editor.putString(SELECTED_PROFILE, id);
        if (!editor.commit()) {
            if (!profileFile(id).delete()) {
                throw new IllegalStateException("Could not remove an unlisted VPN profile");
            }
            throw new IllegalStateException("Could not save VPN profile metadata");
        }
        return id;
    }

    String selectedProfileId() throws Exception {
        List<Profile> profiles = profiles();
        if (profiles.isEmpty()) return null;
        String selected = metadata.getString(SELECTED_PROFILE, null);
        for (Profile profile : profiles) {
            if (profile.id.equals(selected)) return selected;
        }
        setSelectedProfile(profiles.get(0).id);
        return profiles.get(0).id;
    }

    void setSelectedProfile(String profileId) throws Exception {
        if (!validProfileId(profileId) || !profileFile(profileId).isFile()
                || !metadata.contains(PROFILE_PREFIX + profileId)) {
            throw new IllegalArgumentException("VPN profile is unavailable");
        }
        if (!metadata.edit().putString(SELECTED_PROFILE, profileId).commit()) {
            throw new IllegalStateException("Could not select VPN profile");
        }
    }

    byte[] loadSelectedProfile() throws Exception {
        String profileId = selectedProfileId();
        if (profileId == null) return null;
        return readEncrypted(profileFile(profileId));
    }

    void removeProfile(String profileId) throws Exception {
        if (!validProfileId(profileId) || !metadata.contains(PROFILE_PREFIX + profileId)) {
            throw new IllegalArgumentException("VPN profile is unavailable");
        }
        if (!metadata.edit().remove(PROFILE_PREFIX + profileId).commit()) {
            throw new IllegalStateException("Could not remove VPN profile metadata");
        }
        File file = profileFile(profileId);
        if (file.exists() && !file.delete()) {
            throw new IllegalStateException("Could not remove encrypted VPN profile");
        }
        if (profileId.equals(metadata.getString(SELECTED_PROFILE, null))) {
            if (!metadata.edit().remove(SELECTED_PROFILE).commit()) {
                throw new IllegalStateException("Could not clear selected VPN profile");
            }
            selectedProfileId();
        }
    }

    private void migrateLegacyProfile() throws Exception {
        File legacy = new File(context.getFilesDir(), LEGACY_FILE_NAME);
        if (!legacy.isFile() || hasProfiles()) return;
        byte[] config = readEncrypted(legacy);
        try {
            String id = addProfile("Imported WireGuard profile", config);
            setSelectedProfile(id);
        } finally {
            Arrays.fill(config, (byte) 0);
        }
        if (!legacy.delete()) throw new IllegalStateException("Could not finish VPN profile migration");
    }

    private boolean hasProfiles() {
        for (String key : metadata.getAll().keySet()) {
            if (key.startsWith(PROFILE_PREFIX)) return true;
        }
        return false;
    }

    private void writeEncrypted(File destination, byte[] config) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey());
        byte[] encrypted = cipher.doFinal(config);
        byte[] iv = cipher.getIV();
        ByteBuffer output = ByteBuffer.allocate(1 + iv.length + encrypted.length);
        output.put((byte) iv.length).put(iv).put(encrypted);
        try (FileOutputStream stream = new FileOutputStream(destination)) {
            stream.write(output.array());
            stream.getFD().sync();
        }
    }

    private byte[] readEncrypted(File file) throws Exception {
        long length = file.length();
        if (length < 1 + 12 + 16 || length > MAX_CONFIG_BYTES + 64) {
            throw new IllegalStateException("Stored WireGuard configuration is invalid");
        }
        byte[] contents = new byte[(int) length];
        try (FileInputStream stream = new FileInputStream(file)) {
            int offset = 0;
            while (offset < contents.length) {
                int count = stream.read(contents, offset, contents.length - offset);
                if (count < 0) throw new IllegalStateException("Stored WireGuard configuration is truncated");
                offset += count;
            }
        }
        int ivLength = contents[0] & 0xff;
        if (ivLength != 12 || contents.length <= 1 + ivLength) {
            Arrays.fill(contents, (byte) 0);
            throw new IllegalStateException("Stored WireGuard configuration is invalid");
        }
        byte[] iv = Arrays.copyOfRange(contents, 1, 1 + ivLength);
        byte[] ciphertext = Arrays.copyOfRange(contents, 1 + ivLength, contents.length);
        Arrays.fill(contents, (byte) 0);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), new GCMParameterSpec(128, iv));
        return cipher.doFinal(ciphertext);
    }

    private File profileDirectory() {
        return new File(context.getFilesDir(), PROFILE_DIRECTORY);
    }

    private File profileFile(String profileId) {
        if (!validProfileId(profileId)) throw new IllegalArgumentException("Invalid VPN profile id");
        return new File(profileDirectory(), profileId + ".enc");
    }

    private static boolean validProfileId(String profileId) {
        if (profileId == null) return false;
        try {
            return UUID.fromString(profileId).toString().equals(profileId);
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    static final class Profile {
        final String id;
        final String name;

        Profile(String id, String name) {
            this.id = id;
            this.name = name;
        }
    }

    private SecretKey getOrCreateKey() throws Exception {
        KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
        keyStore.load(null);
        if (keyStore.containsAlias(KEY_ALIAS)) {
            return (SecretKey) keyStore.getKey(KEY_ALIAS, null);
        }
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .setKeySize(256)
                .build());
        return generator.generateKey();
    }
}
