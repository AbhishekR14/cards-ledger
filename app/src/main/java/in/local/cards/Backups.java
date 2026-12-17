package in.local.cards;

import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The daily backup: one whole-app file a day in a folder the user picked, keeping the newest
 * seven. It runs when the app opens, off the main thread, so it needs no extra permission and
 * nothing runs in the background. The naming and rotation rules live in {@link AutoBackup}.
 *
 * <p>The folder and its status are device settings in the global file. They are not part of a
 * backup, because Android's access to a folder does not survive a reinstall.
 */
public final class Backups {
 private Backups(){}
 public static final String ENABLED="autoBackup";
 public static final String FOLDER="backupFolder";
 public static final String LAST_DAY="lastAutoBackup";
 public static final String LAST_AT="lastAutoBackupAt";
 public static final String ERROR="autoBackupError";
 static final ZoneId ZONE=ZoneId.of("Asia/Kolkata");
 private static final Object LOCK=new Object();

 /** One saved daily backup in the folder. */
 public static final class Entry {
  public final String name;public final Uri uri;public final long modified,size;
  Entry(String name,Uri uri,long modified,long size){this.name=name;this.uri=uri;this.modified=modified;this.size=size;}
 }

 public static Uri folder(Context context){
  String value=Cards.global(context).getString(FOLDER,"");
  return value.isEmpty()?null:Uri.parse(value);
 }

 /** Backs up if the daily backup is on, a folder is set and today has no backup yet. */
 public static boolean runIfDue(Context context){
  SharedPreferences g=Cards.global(context);
  if(!g.getBoolean(ENABLED,false)||folder(context)==null)return false;
  if(!AutoBackup.due(g.getString(LAST_DAY,""),LocalDate.now(ZONE)))return false;
  return run(context,false);
 }

 /**
  * Writes today's backup and removes the oldest beyond seven. A ledger with no entries at all
  * is not backed up unless asked, so an empty app never pushes good backups out of the rotation.
  * Returns true when a file was written; the outcome is kept in the global file either way.
  */
 public static boolean run(Context context,boolean asked){
  synchronized(LOCK){
   SharedPreferences g=Cards.global(context);
   Uri tree=folder(context);
   if(tree==null){g.edit().putString(ERROR,"Choose a folder first.").apply();return false;}
   LocalDate today=LocalDate.now(ZONE);
   try{
    Vault.Snapshot snapshot=Cards.snapshot(context);
    if(snapshot.rowCount()==0&&!asked){g.edit().putString(LAST_DAY,today.toString()).remove(ERROR).apply();return false;}
    byte[] bytes=Vault.encode(snapshot).getBytes(StandardCharsets.UTF_8);
    ContentResolver resolver=context.getContentResolver();
    Map<String,Uri> existing=children(context,tree);
    String name=AutoBackup.name(today);
    Uri target=existing.get(name);
    if(target==null){
     Uri parent=DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree));
     target=DocumentsContract.createDocument(resolver,parent,"application/json",name);
     if(target==null)throw new IllegalStateException("The folder did not accept a new file");
     existing.put(name,target);
    }
    try(OutputStream out=resolver.openOutputStream(target,"wt")){
     if(out==null)throw new IllegalStateException("The file could not be opened");
     out.write(bytes);
    }
    for(String old:AutoBackup.stale(existing.keySet(),AutoBackup.KEEP)){
     try{DocumentsContract.deleteDocument(resolver,existing.get(old));}catch(Exception ignored){}
    }
    g.edit().putString(LAST_DAY,today.toString()).putLong(LAST_AT,System.currentTimeMillis()).remove(ERROR).apply();
    return true;
   }catch(Exception e){
    String reason=e.getMessage()==null?e.getClass().getSimpleName():e.getMessage();
    if(e instanceof SecurityException)reason="The app no longer has access to the folder. Choose it again.";
    g.edit().putString(ERROR,reason).apply();
    return false;
   }
  }
 }

 /** The daily backups in the folder, newest first. */
 public static List<Entry> list(Context context){
  List<Entry> out=new ArrayList<>();
  Uri tree=folder(context);if(tree==null)return out;
  Map<String,Entry> found=new HashMap<>();
  try(Cursor c=query(context,tree)){
   while(c!=null&&c.moveToNext()){
    String name=c.getString(1);if(AutoBackup.day(name)==null)continue;
    Uri uri=DocumentsContract.buildDocumentUriUsingTree(tree,c.getString(0));
    found.put(name,new Entry(name,uri,c.isNull(2)?0:c.getLong(2),c.isNull(3)?0:c.getLong(3)));
   }
  }catch(Exception ignored){}
  for(String name:AutoBackup.backups(found.keySet()))out.add(found.get(name));
  return out;
 }

 /** The folder's name as the file picker shows it, or an empty string. */
 public static String folderName(Context context){
  Uri tree=folder(context);if(tree==null)return "";
  Uri root=DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree));
  try(Cursor c=context.getContentResolver().query(root,new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME},null,null,null)){
   if(c!=null&&c.moveToFirst())return c.getString(0);
  }catch(Exception ignored){}
  return "";
 }

 static Map<String,Uri> children(Context context,Uri tree){
  Map<String,Uri> out=new HashMap<>();
  try(Cursor c=query(context,tree)){
   while(c!=null&&c.moveToNext())out.put(c.getString(1),DocumentsContract.buildDocumentUriUsingTree(tree,c.getString(0)));
  }
  return out;
 }
 static Cursor query(Context context,Uri tree){
  Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree));
  return context.getContentResolver().query(children,new String[]{
   DocumentsContract.Document.COLUMN_DOCUMENT_ID,DocumentsContract.Document.COLUMN_DISPLAY_NAME,
   DocumentsContract.Document.COLUMN_LAST_MODIFIED,DocumentsContract.Document.COLUMN_SIZE},null,null,null);
 }
}
