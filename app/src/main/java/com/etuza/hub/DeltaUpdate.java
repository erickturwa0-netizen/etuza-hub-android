package com.etuza.hub;

import java.io.*;
import java.security.MessageDigest;
import java.util.zip.GZIPInputStream;

/** Applies the compact ETP1 copy/add patch and verifies the reconstructed APK. */
public final class DeltaUpdate {
    private DeltaUpdate() {}
    public static void apply(String basePath, String patchPath, String outputPath) throws Exception {
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(new FileInputStream(patchPath)));
             RandomAccessFile base = new RandomAccessFile(basePath, "r");
             BufferedOutputStream out = new BufferedOutputStream(new FileOutputStream(outputPath))) {
            byte[] magic = new byte[4]; in.readFully(magic);
            if (magic[0] != 'E' || magic[1] != 'T' || magic[2] != 'P' || magic[3] != '1')
                throw new IOException("Patch format si sahihi");
            byte[] hashBytes = new byte[64]; in.readFully(hashBytes);
            String expected = new String(hashBytes, java.nio.charset.StandardCharsets.US_ASCII);
            byte[] buffer = new byte[64 * 1024];
            boolean ended = false;
            while (!ended) {
                int op = in.read();
                if (op < 0) throw new EOFException("Patch imekatika");
                if (op == 255) { ended = true; continue; }
                if (op == 0) {
                    long offset = in.readLong(); int length = in.readInt();
                    if (offset < 0 || length < 0 || offset + length > base.length()) throw new IOException("Copy range si sahihi");
                    base.seek(offset);
                    int left = length;
                    while (left > 0) {
                        int n = base.read(buffer, 0, Math.min(buffer.length, left));
                        if (n < 0) throw new EOFException("Base APK imekatika");
                        out.write(buffer, 0, n); left -= n;
                    }
                } else if (op == 1) {
                    int length = in.readInt();
                    if (length < 0) throw new IOException("Add length si sahihi");
                    int left = length;
                    while (left > 0) {
                        int n = in.read(buffer, 0, Math.min(buffer.length, left));
                        if (n < 0) throw new EOFException("Patch data imekatika");
                        out.write(buffer, 0, n); left -= n;
                    }
                } else throw new IOException("Patch operation haijulikani");
            }
        }
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new FileInputStream(outputPath)) {
            byte[] b = new byte[65536]; int n;
            while ((n = in.read(b)) != -1) digest.update(b, 0, n);
        }
        StringBuilder actual = new StringBuilder();
        for (byte b : digest.digest()) actual.append(String.format(java.util.Locale.ROOT, "%02x", b & 255));
        // A mismatched digest invalidates the patch; caller falls back to the full APK.
        if (!actual.toString().equalsIgnoreCase(readExpectedHash(patchPath)))
            throw new IOException("SHA-256 haijalingana; patch imekataliwa");
    }
    private static String readExpectedHash(String patchPath) throws Exception {
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(new FileInputStream(patchPath)))) {
            byte[] magic = new byte[4]; in.readFully(magic);
            byte[] hash = new byte[64]; in.readFully(hash);
            return new String(hash, java.nio.charset.StandardCharsets.US_ASCII);
        }
    }
}
