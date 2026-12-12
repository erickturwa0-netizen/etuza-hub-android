package com.etuza.hub;

import android.net.Uri;
import androidx.media3.common.C;
import androidx.media3.datasource.BaseDataSource;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.datasource.HttpDataSource;
import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Reads a progressive media stream as bounded HTTP Range requests.
 * The first request stays small for quick startup; later requests are larger
 * to reduce round trips while seeking and playing multi-gigabyte files.
 */
public final class ChunkedHttpDataSource extends BaseDataSource {
    private static final long INITIAL_CHUNK_SIZE_BYTES = 1024L * 1024L;
    private static final long FOLLOW_UP_CHUNK_SIZE_BYTES = 4L * 1024L * 1024L;

    public static final class Factory implements DataSource.Factory {
        private final DefaultHttpDataSource.Factory httpFactory;

        public Factory(DefaultHttpDataSource.Factory httpFactory) {
            this.httpFactory = httpFactory;
        }

        @Override
        public DataSource createDataSource() {
            return new ChunkedHttpDataSource(httpFactory);
        }
    }

    private final DefaultHttpDataSource.Factory httpFactory;
    private HttpDataSource current;
    private DataSpec originalSpec;
    private Uri uri;
    private long position;
    private long remaining;
    private long resourceLength = C.LENGTH_UNSET;
    private boolean opened;
    private boolean firstChunk = true;

    private ChunkedHttpDataSource(DefaultHttpDataSource.Factory httpFactory) {
        super(true);
        this.httpFactory = httpFactory;
    }

    @Override
    public long open(DataSpec dataSpec) throws IOException {
        originalSpec = dataSpec;
        uri = dataSpec.uri;
        position = dataSpec.position;
        remaining = dataSpec.length;
        resourceLength = C.LENGTH_UNSET;
        firstChunk = true;
        transferInitializing(dataSpec);
        try {
            if (remaining != 0L) openNextChunk();
            opened = true;
            transferStarted(dataSpec);
            // Return the resolved length when Content-Range tells us the total
            // file size. Extractors can then seek directly to metadata near EOF
            // instead of treating a multi-GB source as an unknown-length stream.
            if (dataSpec.length != C.LENGTH_UNSET) return dataSpec.length;
            return remaining;
        } catch (IOException error) {
            closeCurrent();
            throw error;
        }
    }

    private void openNextChunk() throws IOException {
        if (remaining == 0L || (resourceLength != C.LENGTH_UNSET && position >= resourceLength)) {
            return;
        }
        long chunkSize = firstChunk ? INITIAL_CHUNK_SIZE_BYTES : FOLLOW_UP_CHUNK_SIZE_BYTES;
        long requestedLength = remaining == C.LENGTH_UNSET
            ? chunkSize
            : Math.min(chunkSize, remaining);
        DataSpec chunkSpec = originalSpec.buildUpon()
            .setPosition(position)
            .setLength(requestedLength)
            .build();
        current = httpFactory.createDataSource();
        current.open(chunkSpec);
        firstChunk = false;
        if (resourceLength == C.LENGTH_UNSET) {
            resourceLength = readTotalLength(current.getResponseHeaders());
            if (originalSpec.length == C.LENGTH_UNSET && resourceLength != C.LENGTH_UNSET) {
                remaining = Math.max(0L, resourceLength - position);
            }
        }
    }

    private long readTotalLength(Map<String, List<String>> headers) {
        if (headers == null) return C.LENGTH_UNSET;
        for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
            if (!"content-range".equalsIgnoreCase(entry.getKey()) || entry.getValue() == null) continue;
            for (String value : entry.getValue()) {
                int slash = value.lastIndexOf('/');
                if (slash >= 0 && slash + 1 < value.length()) {
                    try {
                        long total = Long.parseLong(value.substring(slash + 1).trim());
                        if (total >= 0L) return total;
                    } catch (NumberFormatException ignored) { }
                }
            }
        }
        return C.LENGTH_UNSET;
    }

    @Override
    public int read(byte[] buffer, int offset, int length) throws IOException {
        if (length == 0) return 0;
        if (remaining == 0L || (resourceLength != C.LENGTH_UNSET && position >= resourceLength)) {
            return C.RESULT_END_OF_INPUT;
        }
        while (true) {
            if (current == null) openNextChunk();
            if (current == null) return C.RESULT_END_OF_INPUT;
            int bytesRead = current.read(buffer, offset, length);
            if (bytesRead == C.RESULT_END_OF_INPUT) {
                closeCurrent();
                if (remaining == 0L || (resourceLength != C.LENGTH_UNSET && position >= resourceLength)) {
                    return C.RESULT_END_OF_INPUT;
                }
                openNextChunk();
                continue;
            }
            if (bytesRead > 0) {
                position += bytesRead;
                if (remaining != C.LENGTH_UNSET) remaining = Math.max(0L, remaining - bytesRead);
                bytesTransferred(bytesRead);
            }
            return bytesRead;
        }
    }

    @Override
    public Uri getUri() {
        return current != null ? current.getUri() : uri;
    }

    @Override
    public Map<String, List<String>> getResponseHeaders() {
        return current != null ? current.getResponseHeaders() : Collections.emptyMap();
    }

    @Override
    public void close() throws IOException {
        IOException failure = null;
        try {
            closeCurrent();
        } catch (IOException error) {
            failure = error;
        }
        if (opened) {
            opened = false;
            transferEnded();
        }
        originalSpec = null;
        if (failure != null) throw failure;
    }

    private void closeCurrent() throws IOException {
        if (current != null) {
            HttpDataSource old = current;
            current = null;
            old.close();
        }
    }
}
