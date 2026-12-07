package top.dcmqht.p780ipsec;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;

/** Minimal read-only provider that hands the bundled trigger APK to the installer. */
public class ApkProvider extends ContentProvider {
    public static final String AUTHORITY = "top.dcmqht.p780ipsec.apk";
    public static final String NAME = "trigger.apk";

    private static final Uri CONTENT_URI = new Uri.Builder().scheme("content")
            .authority(AUTHORITY).appendPath(NAME).build();

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws java.io.FileNotFoundException {
        if (!CONTENT_URI.equals(uri) || !"r".equals(mode)) {
            throw new java.io.FileNotFoundException("Unsupported URI or access mode");
        }
        File f = new File(getContext().getCacheDir(), NAME);
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public String getType(Uri uri) {
        return CONTENT_URI.equals(uri) ? "application/vnd.android.package-archive" : null;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] args, String order) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] args) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] args) {
        return 0;
    }
}
