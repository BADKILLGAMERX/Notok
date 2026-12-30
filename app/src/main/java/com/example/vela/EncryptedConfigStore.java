package com.example.vela;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.security.KeyStore;
import java.util.Arrays;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

final class EncryptedConfigStore {
    private static final String KEY_ALIAS = "vale_wireguard_config";
    private static final String FILE_NAME = "wireguard-profile.enc";
    private static final int MAX_CONFIG_BYTES = 1024 * 1024;
    private final Context context;

    EncryptedConfigStore(Context context) {
        this.context = context.getApplicationContext();
    }

    boolean exists() {
        return new File(context.getFilesDir(), FILE_NAME).isFile();
    }

    void save(byte[] config) throws Exception {
        if (config.length == 0 || config.length > MAX_CONFIG_BYTES) {
            throw new IllegalArgumentException("WireGuard configuration size is invalid");
        }
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey());
        byte[] encrypted = cipher.doFinal(config);
        byte[] iv = cipher.getIV();
        ByteBuffer output = ByteBuffer.allocate(1 + iv.length + encrypted.length);
        output.put((byte) iv.length).put(iv).put(encrypted);
        try (FileOutputStream stream = context.openFileOutput(FILE_NAME, Context.MODE_PRIVATE)) {
            stream.write(output.array());
            stream.getFD().sync();
        }
    }

    byte[] load() throws Exception {
        File file = new File(context.getFilesDir(), FILE_NAME);
        if (!file.isFile()) return null;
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
