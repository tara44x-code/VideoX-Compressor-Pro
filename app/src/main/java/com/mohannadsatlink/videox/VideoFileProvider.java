package com.mohannadsatlink.videox;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;

public final class VideoFileProvider extends ContentProvider {
    @Override public boolean onCreate() { return true; }

    private File resolve(Uri uri) throws FileNotFoundException {
        File root = Storage.outputDir(getContext());
        if (uri.getLastPathSegment() == null) throw new FileNotFoundException("Invalid path");
        File file = new File(root, uri.getLastPathSegment());
        try {
            if (!file.getCanonicalPath().startsWith(root.getCanonicalPath() + File.separator))
                throw new FileNotFoundException("Invalid path");
        } catch (Exception e) { throw new FileNotFoundException("Invalid path"); }
        if (!file.isFile()) throw new FileNotFoundException(file.getName());
        return file;
    }

    @Override public String getType(Uri uri) { return Storage.mime(uri.getLastPathSegment()); }
    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        return ParcelFileDescriptor.open(resolve(uri), ParcelFileDescriptor.MODE_READ_ONLY);
    }
    @Override public Cursor query(Uri uri, String[] projection, String selection,
                                  String[] selectionArgs, String sortOrder) {
        try {
            File f = resolve(uri);
            String[] columns = projection == null ? new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE} : projection;
            Object[] row = new Object[columns.length];
            for (int i = 0; i < columns.length; i++) row[i] = OpenableColumns.DISPLAY_NAME.equals(columns[i]) ? f.getName() : OpenableColumns.SIZE.equals(columns[i]) ? (Object) f.length() : null;
            MatrixCursor c = new MatrixCursor(columns); c.addRow(row);
            return c;
        } catch (FileNotFoundException e) { return null; }
    }
    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String selection, String[] selectionArgs) { return 0; }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) { return 0; }
}
