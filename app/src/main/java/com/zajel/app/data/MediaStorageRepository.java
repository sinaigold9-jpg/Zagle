package com.zajel.app.data;

import java.io.File;
import java.io.IOException;

/**
 * Provider-neutral contract for persisting media outside the database.
 *
 * Implementations may use Supabase Storage, Backblaze B2,
 * or another supported media storage provider.
 */
public interface MediaStorageRepository {

    /**
     * Uploads a local file to the configured media storage provider.
     *
     * @param bearerToken authenticated user's access token
     * @param file local file to upload
     * @param path requested storage path
     * @param mimeType media MIME type
     * @return metadata for the uploaded media
     */
    StoredMedia upload(
            String bearerToken,
            File file,
            String path,
            String mimeType
    ) throws Exception;

    default StoredMedia uploadChannel(
            String bearerToken,
            File file,
            String path,
            String mimeType
    ) throws Exception {
        return upload(bearerToken, file, path, mimeType);
    }
        default StoredMedia uploadChannelAvatar(
            String bearerToken,
            File file,
            String path,
            String mimeType
    ) throws Exception {
        return uploadChannel(
                bearerToken,
                file,
                path,
                mimeType
        );
        }
    /**
     * Downloads media into the specified local destination.
     *
     * The storage implementation is responsible for obtaining
     * an authorized download URL and writing the response to
     * the destination file.
     *
     * @param bearerToken authenticated user's access token
     * @param storagePath stored media identifier or path
     * @param destination destination file on the device
     */
    default void download(
            String bearerToken,
            String storagePath,
            File destination
    ) throws Exception {
        throw new IOException(
                "Media download is not supported by this storage provider"
        );
    }

    /**
     * Metadata returned after a successful upload.
     */
    final class StoredMedia {
        public final String path;
        public final long sizeBytes;

        public StoredMedia(String path, long sizeBytes) {
            this.path = path;
            this.sizeBytes = sizeBytes;
        }
    }
}
