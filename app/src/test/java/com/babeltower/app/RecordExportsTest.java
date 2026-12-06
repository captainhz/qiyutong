package com.babeltower.app;
import org.junit.Test;
import org.junit.Rule;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk=28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RecordExportsTest {
 @Rule public TemporaryFolder temp=new TemporaryFolder();
 private File record(long time) {return new File(time+"-"+UUID.randomUUID()+".txt");}
 @Test public void namesUseRecordDateAndStableCollisionFreeSequence() throws Exception {
  Calendar day=new GregorianCalendar(2026,Calendar.NOVEMBER,17,12,0);
  File first=record(day.getTimeInMillis()),second=record(day.getTimeInMillis()+1);
  RecordExports exports=new RecordExports(temp.getRoot());
  assertEquals("20261117-02",exports.baseName(first,new HashSet<>(Arrays.asList("20261117-01.pdf"))));
  assertEquals("20261117-03",exports.baseName(second,new HashSet<>(Arrays.asList("20261117-01.pdf"))));
  assertEquals("20261117-02",new RecordExports(temp.getRoot()).baseName(first,Collections.emptySet()));
  day.add(Calendar.DATE,1);
  assertEquals("20261118-01",exports.baseName(record(day.getTimeInMillis()),Collections.emptySet()));
 }
 @Test public void textHasBomWindowsLineEndingsAndOriginalContent() throws Exception {
  TranscriptFiles files=new TranscriptFiles(temp.getRoot());TranscriptSession session=new TranscriptSession("豆包");
  session.update(true,"1","Please open your books.",true,true);
  session.update(false,"1","请打开课本。",true,true);files.save(session);
  File record=files.named(session.fileName);RecordExports exports=files.exports();
  byte[] bytes=Files.readAllBytes(exports.text(files,record).toPath());
  assertEquals("\ufeff"+files.read(record).replace("\n","\r\n"),new String(bytes,StandardCharsets.UTF_8));
  assertArrayEquals(bytes,Files.readAllBytes(new RecordExports(temp.getRoot()).text(files,record).toPath()));
  File txt=exports.text(files,record),pdf=exports.pdf(files,record);
  assertTrue(exports.deleteCached(record));assertFalse(txt.exists());assertFalse(pdf.exists());
  assertTrue(record.exists());
 }
 @Test public void pdfShowsBodyImmediatelyAndPaginatesLongRecords() throws Exception {
  File dir=new File(System.getProperty("babel.previewDir"));dir.mkdirs();
  String text="祺语通翻译记录\n2026年11月17日\n豆包\n\n【中文译文】\n今天我们学习如何用英文讨论一个问题。\n\n【外文原文】\nToday we will learn how to discuss a problem in English.\n";
  File output=new File(dir,"record-export.pdf");
  try(FileOutputStream stream=new FileOutputStream(output)) {assertEquals(1,RecordExports.writePdf(text,stream));}
  try(FileInputStream in=new FileInputStream(output)){byte[] header=new byte[5];assertEquals(5,in.read(header));assertEquals("%PDF-",new String(header,StandardCharsets.US_ASCII));}
  StringBuilder longText=new StringBuilder(text);
  for(int i=1;i<=100;i++)longText.append(i+". 英语课堂记录：请读出这一句完整的英文。\nPlease read this complete sentence aloud.\n");
  longText.append("记录结束 END OF RECORD\n");
  try(FileOutputStream stream=new FileOutputStream(new File(dir,"record-export-multipage.pdf"))) {assertTrue(RecordExports.writePdf(longText.toString(),stream)>3);}
 }
}
