package com.fensoft.c4;

import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.*;

/** Only the current, fully verified private-cache APK is readable via a temporary URI grant. */
public final class ApkUpdateProvider extends ContentProvider {
    @Override public boolean onCreate(){return true;}
    private File checked(Uri uri)throws FileNotFoundException{
        try{
            UpdatePolicy.require(uri!=null&&"content".equals(uri.getScheme())&&"com.fensoft.c4.apkupdates".equals(uri.getAuthority())&&uri.getQuery()==null&&uri.getFragment()==null&&uri.getPath().matches("/verified/update-[a-f0-9-]{36}\\.apk"),"URI APK refusée");
            return AppUpdater.verifiedFile(getContext(),uri);
        }catch(IOException e){throw new FileNotFoundException(e.getMessage());}
    }
    @Override public ParcelFileDescriptor openFile(Uri uri,String mode)throws FileNotFoundException{
        if(!"r".equals(mode))throw new FileNotFoundException("Lecture seule");
        return ParcelFileDescriptor.open(checked(uri),ParcelFileDescriptor.MODE_READ_ONLY);
    }
    @Override public String getType(Uri uri){try{checked(uri);return "application/vnd.android.package-archive";}catch(FileNotFoundException e){return null;}}
    @Override public Cursor query(Uri uri,String[] projection,String selection,String[] args,String sort){
        try{
            File file=checked(uri);String[] cols=projection==null?new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE}:projection;
            MatrixCursor cursor=new MatrixCursor(cols);Object[] row=new Object[cols.length];for(int i=0;i<cols.length;i++){if(OpenableColumns.DISPLAY_NAME.equals(cols[i]))row[i]="CANorama.apk";else if(OpenableColumns.SIZE.equals(cols[i]))row[i]=file.length();}cursor.addRow(row);return cursor;
        }catch(FileNotFoundException e){return null;}
    }
    @Override public Uri insert(Uri uri,ContentValues values){throw new SecurityException("Lecture seule");}
    @Override public int update(Uri uri,ContentValues values,String selection,String[] args){throw new SecurityException("Lecture seule");}
    @Override public int delete(Uri uri,String selection,String[] args){throw new SecurityException("Lecture seule");}
}
