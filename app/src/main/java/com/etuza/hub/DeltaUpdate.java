package com.etuza.hub;

import java.io.*;
import java.security.MessageDigest;
import java.util.zip.GZIPInputStream;

/** Applies ETP1/ETP2 copy-add patches and reports reconstructed APK progress. */
public final class DeltaUpdate {
    public interface ProgressListener {
        void onProgress(long writtenBytes, long totalBytes);
    }
    private DeltaUpdate() {}

    public static void apply(String basePath, String patchPath, String outputPath,
                             ProgressListener listener) throws Exception {
        long totalBytes;
        try (DataInputStream header = new DataInputStream(new GZIPInputStream(new FileInputStream(patchPath)))) {
            byte[] magic = new byte[4]; header.readFully(magic);
            if (!validMagic(magic)) throw new IOException("Patch format si sahihi");
            byte[] hash = new byte[64]; header.readFully(hash);
            totalBytes = magic[3] == '2' ? header.readLong() : -1L;
            if (totalBytes < -1L) throw new IOException("Patch target size si sahihi");
        }

        long written = 0L;
        if (listener != null) listener.onProgress(0L, totalBytes);
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(new FileInputStream(patchPath)));
             RandomAccessFile base = new RandomAccessFile(basePath, "r");
             BufferedOutputStream out = new BufferedOutputStream(new FileOutputStream(outputPath))) {
            byte[] magic = new byte[4]; in.readFully(magic);
            byte[] hashBytes = new byte[64]; in.readFully(hashBytes);
            if (magic[3] == '2') in.readLong();
            byte[] buffer = new byte[64 * 1024];
            boolean ended = false;
            while (!ended) {
                int op = in.read();
                if (op < 0) throw new EOFException("Patch imekatika");
                if (op == 255) { ended = true; continue; }
                if (op == 0) {
                    long offset = in.readLong(); int length = in.readInt();
                    if (offset < 0 || length < 0 || offset + length > base.length())
                        throw new IOException("Copy range si sahihi");
                    base.seek(offset);
                    int left = length;
                    while (left > 0) {
                        int n = base.read(buffer, 0, Math.min(buffer.length, left));
                        if (n < 0) throw new EOFException("Base APK imekatika");
                        out.write(buffer, 0, n); left -= n; written += n;
                        if (listener != null) listener.onProgress(written, totalBytes);
                    }
                } else if (op == 1) {
                    int length = in.readInt();
                    if (length < 0) throw new IOException("Add length si sahihi");
                    int left = length;
                    while (left > 0) {
                        int n = in.read(buffer, 0, Math.min(buffer.length, left));
                        if (n < 0) throw new EOFException("Patch data imekatika");
                        out.write(buffer, 0, n); left -= n; written += n;
                        if (listener != null) listener.onProgress(written, totalBytes);
                    }
                } else throw new IOException("Patch operation haijulikani");
            }
        }
        if (totalBytes >= 0L && written != totalBytes)
            throw new IOException("Ukubwa wa APK iliyotengenezwa haujalingana");
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new FileInputStream(outputPath)) {
            byte[] b = new byte[65536]; int n;
            while ((n = in.read(b)) != -1) digest.update(b, 0, n);
        }
        StringBuilder actual = new StringBuilder();
        for (byte b : digest.digest()) actual.append(String.format(java.util.Locale.ROOT, "%02x", b & 255));
        if (!actual.toString().equalsIgnoreCase(readExpectedHash(patchPath)))
            throw new IOException("SHA-256 haijalingana; patch imekataliwa");
        if (listener != null) listener.onProgress(written, totalBytes >= 0L ? totalBytes : written);
    }

    private static boolean validMagic(byte[] magic) {
        return magic[0] == 'E' && magic[1] == 'T' && magic[2] == 'P' &&
            (magic[3] == '1' || magic[3] == '2');
    }

    private static String readExpectedHash(String patchPath) throws Exception {
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(new FileInputStream(patchPath)))) {
            byte[] magic = new byte[4]; in.readFully(magic);
            if (!validMagic(magic)) throw new IOException("Patch format si sahihi");
            byte[] hash = new byte[64]; in.readFully(hash);
            return new String(hash, java.nio.charset.StandardCharsets.US_ASCII);
        }
    }
}