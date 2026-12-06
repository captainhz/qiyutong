package com.babeltower.app;

import android.content.Context;
import android.content.pm.ProviderInfo;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.provider.DocumentsProvider;
import org.junit.Before;
import org.junit.Test;
import org.junit.Rule;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowContentResolver;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,shadows=StationCopiesTest.QueryAdapter.class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
public class StationCopiesTest {
    static final String AUTH="test.x5.documents", ROOT="vendor-station-id";
    @Rule public TemporaryFolder temp=new TemporaryFolder();
    Context context; FakeDocuments provider; Uri tree; TranscriptFiles files; TranscriptSession session;
    @Before public void setup() throws Exception {
        context=RuntimeEnvironment.getApplication();
        context.getSharedPreferences("station_copies",0).edit().clear().commit();
        provider=new FakeDocuments(); provider.storage=temp.newFolder();
        ProviderInfo info=new ProviderInfo(); info.authority=AUTH; info.exported=true; info.grantUriPermissions=true;
        info.readPermission=info.writePermission="android.permission.MANAGE_DOCUMENTS";
        provider.attachInfo(context,info);
        ShadowContentResolver.registerProviderInternal(AUTH,provider);
        tree=DocumentsContract.buildTreeDocumentUri(AUTH,ROOT);
        files=new TranscriptFiles(context.getFilesDir());
        session=new TranscriptSession("豆包");
        session.update(true,"1","Please open your books.",true,true);
        session.update(false,"1","请打开课本。",true,true);
        files.save(session);
    }
    private String copy() throws Exception {
        return StationCopies.copy(context.getContentResolver(),tree,files,Collections.singletonList(files.named(session.fileName)));
    }
    @org.robolectric.annotation.Implements(DocumentsProvider.class)
    public static class QueryAdapter extends org.robolectric.shadows.ShadowContentProvider {
        @org.robolectric.annotation.RealObject DocumentsProvider real;
        @org.robolectric.annotation.Implementation
        protected Cursor query(Uri uri,String[] projection,String selection,String[] args,String sort) {
            return real.query(uri,projection,new android.os.Bundle(),null);
        }
    }
    private Node exported(String extension) {
        for(Node node:provider.nodes.values())if(node.name.endsWith(extension))return node;
        throw new AssertionError("Missing export: "+extension);
    }
    @Test public void recognizesUserSelectedVendorFolderWithoutHardcodedAndroidAuthority() {
        assertTrue(StationCopies.isStation(context.getContentResolver(),tree));
        provider.rootName="其他目录";
        assertFalse(StationCopies.isStation(context.getContentResolver(),tree));
        assertFalse(StationCopies.isStation(context.getContentResolver(),Uri.parse("file:///文件驿站")));
    }
    private Node addPublic(String name, File source, String parent) throws Exception {
        String id = provider.createDocument(parent, "application/octet-stream", name);
        Node node = provider.nodes.get(id);
        Files.copy(source.toPath(), node.file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        return node;
    }
    private String folder() throws Exception {
        for (Node node : provider.nodes.values()) if (node.name.equals("祺语通")) return node.id;
        return provider.createDocument(ROOT, Document.MIME_TYPE_DIR, "祺语通");
    }
    private Map<String,byte[]> archiveEntries() throws Exception {
        Map<String,byte[]> entries = new HashMap<>();
        try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(exported(".zip").file)) {
            for (Enumeration<? extends java.util.zip.ZipEntry> all = zip.entries(); all.hasMoreElements();) {
                java.util.zip.ZipEntry entry=all.nextElement();
                try(InputStream input=zip.getInputStream(entry);ByteArrayOutputStream bytes=new ByteArrayOutputStream()) {
                    byte[] block=new byte[8192];for(int n;(n=input.read(block))!=-1;)bytes.write(block,0,n);
                    entries.put(entry.getName(),bytes.toByteArray());
                }
            }
        }
        return entries;
    }
    @Test public void archivesPdfAndTxtTogetherWithoutPublicLooseDocuments() throws Exception {
        assertTrue(copy().contains("已归档 1 天"));
        assertEquals(2,provider.nodes.size());
        Node node=exported(".zip");
        assertEquals("祺语通",provider.nodes.get(node.parent).name);
        assertTrue(node.name.matches("[0-9]{8}-01\\.zip"));
        assertEquals("application/zip",node.mime);
        Map<String,byte[]> entries=archiveEntries();
        String base=files.exports().baseName(files.named(session.fileName),Collections.emptySet());
        assertTrue(entries.containsKey(base+".pdf"));
        assertEquals("\ufeff"+files.read(files.named(session.fileName)).replace("\n","\r\n"),
            new String(entries.get(base+".txt"),StandardCharsets.UTF_8));
    }
    @Test public void repeatedSyncDoesNotCreateDuplicateArchives() throws Exception {
        copy();String id=exported(".zip").id;
        assertTrue(copy().contains("已归档 1 天"));
        assertEquals(2,provider.nodes.size());assertEquals(id,exported(".zip").id);
    }
    @Test public void migratesVerifiedLegacyCopiesAndPreservesOtherBooks() throws Exception {
        File record=files.named(session.fileName);
        String base=files.exports().baseName(record,Collections.emptySet());
        Node txt=addPublic(base+".txt",files.exports().text(files,record),folder());
        Node pdf=addPublic(base+".pdf",files.exports().pdf(files,record),folder());
        Node legacy=addPublic("祺语通-"+record.getName(),record,ROOT);
        String foreign=provider.createDocument(folder(),"application/pdf",base.replace("-01","-99")+".pdf");
        Files.write(provider.nodes.get(foreign).file.toPath(),"user book".getBytes(StandardCharsets.UTF_8));
        assertTrue(copy().contains("已整理 3 个旧文件"));
        assertFalse(provider.nodes.containsKey(txt.id));assertFalse(provider.nodes.containsKey(pdf.id));
        assertFalse(provider.nodes.containsKey(legacy.id));assertTrue(provider.nodes.containsKey(foreign));
        assertEquals(3,archiveEntries().size());
    }
    @Test public void growingDayKeepsArchivedRecordsWhosePrivateOriginalWasDeleted() throws Exception {
        copy();String first=files.exports().baseName(files.named(session.fileName),Collections.emptySet());
        files.delete(files.named(session.fileName));
        TranscriptSession next=new TranscriptSession("豆包");
        next.update(true,"1","A second lesson.",true,true);next.update(false,"1","第二堂课。",true,true);files.save(next);
        provider.failWrite=true;
        assertTrue(StationCopies.copy(context.getContentResolver(),tree,files,files.search("")).contains("待重试 1 项"));
        assertEquals(2,provider.nodes.size());assertEquals(3,archiveEntries().size());
        provider.failWrite=false;
        String result=StationCopies.copy(context.getContentResolver(),tree,files,files.search(""));
        assertTrue(result.contains("已归档 1 天"));assertEquals(2,provider.nodes.size());
        Map<String,byte[]> entries=archiveEntries();assertEquals(5,entries.size());
        assertTrue(entries.containsKey(first+".txt"));
    }
    @Test public void failedWritePreservesLegacyAndOriginalUntilRetryVerifiesArchive() throws Exception {
        File record=files.named(session.fileName);
        String base=files.exports().baseName(record,Collections.emptySet());
        Node legacy=addPublic(base+".txt",files.exports().text(files,record),folder());
        provider.failWrite=true;
        assertTrue(copy().contains("待重试 1 项"));assertTrue(provider.nodes.containsKey(legacy.id));
        assertEquals(2,provider.nodes.size());assertTrue(record.isFile());
        provider.failWrite=false;
        assertTrue(copy().contains("已整理 1 个旧文件"));assertFalse(provider.nodes.containsKey(legacy.id));
        assertEquals(2,provider.nodes.size());
    }
    @Test public void changedPublicFileIsPreservedWhenItCannotBeRecognized() throws Exception {
        File record=files.named(session.fileName);
        String base=files.exports().baseName(record,Collections.emptySet());
        String foreign=provider.createDocument(folder(),"text/plain",base+".txt");
        Files.write(provider.nodes.get(foreign).file.toPath(),"existing user file".getBytes(StandardCharsets.UTF_8));
        copy();assertTrue(provider.nodes.containsKey(foreign));
        assertEquals("existing user file",new String(Files.readAllBytes(provider.nodes.get(foreign).file.toPath()),StandardCharsets.UTF_8));
    }
    @Test public void damagedPreviousArchiveStopsCleanupAndKeepsOldFiles() throws Exception {
        copy();Node archive=exported(".zip");
        Files.write(archive.file.toPath(),"broken archive".getBytes(StandardCharsets.UTF_8));
        File record=files.named(session.fileName);
        String base=files.exports().baseName(record,Collections.emptySet());
        Node legacy=addPublic(base+".txt",files.exports().text(files,record),folder());
        assertTrue(copy().contains("待重试 1 项"));
        assertTrue(provider.nodes.containsKey(legacy.id));assertTrue(provider.nodes.containsKey(archive.id));
    }
    @Test public void savedRecordAutomaticallyArchivesAndMissingPermissionIsExplicit() throws Exception {
        AtomicReference<String> result=new AtomicReference<>();
        StationCopies.copySaved(context,files.named(session.fileName),result::set);
        assertTrue(result.get().contains("授权"));assertTrue(provider.nodes.isEmpty());
        StationCopies.link(context,tree);CountDownLatch done=new CountDownLatch(1);
        StationCopies.copySaved(context,files.named(session.fileName),message -> {result.set(message);done.countDown();});
        assertTrue(done.await(15,TimeUnit.SECONDS));assertTrue(result.get().contains("已归档 1 天"));
        assertEquals(result.get(),StationCopies.lastStatus(context));
    }
    static final class Node {
        String id,parent,name,mime;File file;
        Node(String id,String parent,String name,String mime,File file){this.id=id;this.parent=parent;this.name=name;this.mime=mime;this.file=file;}
    }
    public static class FakeDocuments extends DocumentsProvider {
        File storage; String rootName="文件驿站"; boolean failWrite;
        final Map<String,Node> nodes=new LinkedHashMap<>(); int sequence;
        @Override public boolean onCreate(){return true;}
        @Override public Cursor queryRoots(String[] projection){return new MatrixCursor(new String[]{"root_id"});}
        @Override public Cursor queryDocument(String id,String[] projection) throws FileNotFoundException {
            MatrixCursor cursor=new MatrixCursor(projection); add(cursor,id);return cursor;
        }
        private void add(MatrixCursor cursor,String id) throws FileNotFoundException {
            Node node=nodes.get(id);boolean root=ROOT.equals(id);if(!root&&node==null)throw new FileNotFoundException();
            Object[] row=new Object[cursor.getColumnCount()];String[] columns=cursor.getColumnNames();
            for(int i=0;i<columns.length;i++) {
                switch(columns[i]) {
                    case Document.COLUMN_DOCUMENT_ID: row[i]=id;break;
                    case Document.COLUMN_DISPLAY_NAME: row[i]=root?rootName:node.name;break;
                    case Document.COLUMN_MIME_TYPE: row[i]=root?Document.MIME_TYPE_DIR:node.mime;break;
                    case Document.COLUMN_FLAGS: row[i]=(root||Document.MIME_TYPE_DIR.equals(node.mime))?Document.FLAG_DIR_SUPPORTS_CREATE:Document.FLAG_SUPPORTS_WRITE|Document.FLAG_SUPPORTS_RENAME|Document.FLAG_SUPPORTS_DELETE;break;
                    case Document.COLUMN_SIZE: row[i]=root?0:node.file.length();break;
                }
            }
            cursor.addRow(row);
        }
        @Override public Cursor queryChildDocuments(String parent,String[] projection,String sort) throws FileNotFoundException {
            MatrixCursor cursor=new MatrixCursor(projection);
            for(Node node:nodes.values()) if(node.parent.equals(parent))add(cursor,node.id);
            return cursor;
        }
        @Override public boolean isChildDocument(String parent,String child){return ROOT.equals(parent)&&(ROOT.equals(child)||nodes.containsKey(child));}
        @Override public String createDocument(String parent,String mime,String name) throws FileNotFoundException {
            if(!ROOT.equals(parent)&&!nodes.containsKey(parent))throw new FileNotFoundException();
            String id="file-"+(++sequence);File file=new File(storage,id);
            try {if(!file.createNewFile())throw new IOException();}catch(IOException e){throw new FileNotFoundException();}
            nodes.put(id,new Node(id,parent,name,mime,file));return id;
        }
        @Override public String renameDocument(String id,String name){nodes.get(id).name=name;return id;}
        @Override public void deleteDocument(String id){Node node=nodes.remove(id);if(node!=null)node.file.delete();}
        @Override public ParcelFileDescriptor openDocument(String id,String mode,CancellationSignal signal) throws FileNotFoundException {
            if(failWrite&&mode.contains("w"))throw new FileNotFoundException("Synthetic storage failure");
            return ParcelFileDescriptor.open(nodes.get(id).file,ParcelFileDescriptor.parseMode(mode));
        }
    }
}
