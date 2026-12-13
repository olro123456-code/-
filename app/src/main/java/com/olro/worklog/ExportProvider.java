package com.olro.worklog;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * Work hours app only. Hands the copy of the old delivery notes (written by the page on start)
 * to the delivery notes app, and to no other app: the caller must be that package, signed
 * with the same key as this one. Read only.
 */
public class ExportProvider extends ContentProvider {

    static final String FILE = "export/teudot.json";
    private static final String READER = "com.olro.worklog.teudot";

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new SecurityException("read only");
        String caller = getCallingPackage();
        PackageManager pm = getContext().getPackageManager();
        if (!READER.equals(caller)
                || pm.checkSignatures(caller, getContext().getPackageName()) != PackageManager.SIGNATURE_MATCH)
            throw new SecurityException("not allowed");
        File f = new File(getContext().getFilesDir(), FILE);
        if (!f.exists()) throw new FileNotFoundException();
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Cursor query(Uri uri, String[] p, String s, String[] a, String o) {
        return null;
    }

    @Override
    public String getType(Uri uri) {
        return "application/json";
    }

    @Override
    public Uri insert(Uri uri, ContentValues v) {
        return null;
    }

    @Override
    public int delete(Uri uri, String s, String[] a) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues v, String s, String[] a) {
        return 0;
    }
}
