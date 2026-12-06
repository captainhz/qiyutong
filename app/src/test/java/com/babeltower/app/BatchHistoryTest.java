package com.babeltower.app;

import android.app.AlertDialog;
import android.os.Looper;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ListView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowAlertDialog;
import java.io.File;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28)
@LooperMode(LooperMode.Mode.PAUSED)
public class BatchHistoryTest {
    private static Object field(Object target, String name) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    private static void flush(TranscriptHistoryActivity activity) throws Exception {
        ExecutorService worker = (ExecutorService) field(activity, "work");
        // UI callbacks can schedule a refreshed search after the background operation.
        for (int step = 0; step < 3; step++) {
            worker.submit(() -> {}).get(5, TimeUnit.SECONDS);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
        }
    }

    private File record(TranscriptFiles files, TranscriptCatalog catalog, String title) throws Exception {
        TranscriptSession session = new TranscriptSession("测试");
        session.update(true, "stream", "A classroom sentence.", false, false);
        session.update(false, "stream", "课堂记录。", false, false);
        files.save(session);
        File record = files.named(session.fileName);
        catalog.rename(record, title);
        return record;
    }

    @Test public void batchMoveIsAtomicWhenAnInputHasDisappeared() throws Exception {
        File directory = RuntimeEnvironment.getApplication().getFilesDir();
        TranscriptFiles files = new TranscriptFiles(directory);
        TranscriptCatalog catalog = new TranscriptCatalog(directory);
        File first = record(files, catalog, "第一课");
        File second = record(files, catalog, "第二课");
        String folder = catalog.createFolder("英语课", null);
        File missing = new File(directory, "missing.txt");
        assertThrows(IllegalArgumentException.class, () -> catalog.moveAll(Arrays.asList(first, missing), folder));
        assertEquals(TranscriptCatalog.UNFILED, catalog.read().folder(first));
        catalog.moveAll(Arrays.asList(first, second), folder);
        TranscriptCatalog.Snapshot saved = new TranscriptCatalog(directory).read();
        assertEquals(folder, saved.folder(first));
        assertEquals(folder, saved.folder(second));
        assertEquals("第一课", saved.title(first));
        assertTrue(files.read(first).contains("课堂记录。"));
    }

    @Test public void allSelectionUsesFilteredListAndCanMoveCancelAndDelete() throws Exception {
        File directory = RuntimeEnvironment.getApplication().getFilesDir();
        TranscriptFiles files = new TranscriptFiles(directory);
        TranscriptCatalog catalog = new TranscriptCatalog(directory);
        File first = record(files, catalog, "选中第一课");
        File second = record(files, catalog, "选中第二课");
        File outside = record(files, catalog, "保留课程");
        String folder = catalog.createFolder("课堂", null);
        try (ActivityController<TranscriptHistoryActivity> controller =
                Robolectric.buildActivity(TranscriptHistoryActivity.class).setup()) {
            TranscriptHistoryActivity activity = controller.get();
            flush(activity);
            EditText query = (EditText) field(activity, "query");
            query.setText("选中");
            query.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
            flush(activity);
            ListView list = (ListView) field(activity, "list");
            assertEquals(2, list.getCount());
            ((Button) field(activity, "batchToggle")).performClick();
            ((Button) field(activity, "selectAll")).performClick();
            assertEquals(2, list.getCheckedItemCount());
            ((Button) field(activity, "selectAll")).performClick();
            assertEquals(0, list.getCheckedItemCount());
            assertFalse(((Button) field(activity, "deleteSelected")).isEnabled());
            ((Button) field(activity, "selectAll")).performClick();
            ((Button) field(activity, "moveSelected")).performClick();
            AlertDialog move = ShadowAlertDialog.getLatestAlertDialog();
            move.getListView().performItemClick(null, 1, 1);
            flush(activity);
            assertEquals(folder, catalog.read().folder(first));
            assertEquals(folder, catalog.read().folder(second));
            assertEquals(TranscriptCatalog.UNFILED, catalog.read().folder(outside));

            ((Button) field(activity, "batchToggle")).performClick();
            ((Button) field(activity, "selectAll")).performClick();
            ((Button) field(activity, "deleteSelected")).performClick();
            ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
            flush(activity);
            assertTrue(first.isFile());
            assertTrue(second.isFile());
            ((Button) field(activity, "deleteSelected")).performClick();
            ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            flush(activity);
            assertFalse(first.exists());
            assertFalse(second.exists());
            assertTrue(outside.isFile());
            assertEquals(0, list.getCount());
        }
    }
}
