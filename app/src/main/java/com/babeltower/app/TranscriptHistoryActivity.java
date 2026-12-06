package com.babeltower.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.io.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class TranscriptHistoryActivity extends Activity {
    private static final int EXPORT = 1;
    private static final int SELECT_STATION = 2;
    private static final int PREVIEW_LIMIT = 24000;
    private static final String ALL = "all";
    private final ExecutorService work = Executors.newSingleThreadExecutor();
    private TranscriptFiles files;
    private TranscriptCatalog catalog;
    private TranscriptCatalog.Snapshot catalogView;
    private String folder = ALL;
    private Button folderPicker;
    private Button folderManager;
    private File pendingExport;
    private EditText query;
    private TextView status;
    private TextView stationStatus;
    private ListView list;
    private int searchGeneration;
    private final Set<String> selectedRecords = new LinkedHashSet<>();
    private List<File> visibleRecords = new ArrayList<>();
    private String visibleTerm = "";
    private boolean selecting;
    private boolean batchBusy;
    private boolean loading;
    private Button batchToggle, selectAll, moveSelected, deleteSelected;
    private LinearLayout batchActions;
    private TextView selectedCount;
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener stationUpdates=(preferences,key) -> {
        if("status".equals(key)) runOnUiThread(() -> { if(!isDestroyed()) refreshStationStatus(); });
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Ui.configure(this);
        files = new TranscriptFiles(getFilesDir());
        catalog = new TranscriptCatalog(getFilesDir());
        if (state != null) {
            pendingExport = files.named(state.getString("export"));
            folder = state.getString("folder", ALL);
            selecting = state.getBoolean("selecting");
            ArrayList<String> savedSelection = state.getStringArrayList("selectedRecords");
            if (savedSelection != null) selectedRecords.addAll(savedSelection);
        }
        LinearLayout root = Ui.column(this);
        root.setBackgroundColor(Ui.BG);
        int padding = Ui.dp(this, 14);
        root.setPadding(padding, padding, padding, padding);
        setContentView(root);
        Ui.applySystemInsets(root);
        Button back = Ui.button(this, "‹  返回字幕", false);
        root.addView(back, Ui.full(this, 0));
        back.setOnClickListener(view -> { if (selecting) endSelection(); else finish(); });
        LinearLayout heading = new LinearLayout(this);
        heading.setGravity(android.view.Gravity.CENTER_VERTICAL);
        heading.addView(Ui.title(this, "字幕记录", 24), new LinearLayout.LayoutParams(0, -2, 1));
        batchToggle = Ui.button(this, "批量管理", false);
        heading.addView(batchToggle);
        batchToggle.setOnClickListener(view -> {
            if (selecting) endSelection();
            else {
                selecting = true;
                showResults(visibleRecords, visibleTerm, catalogView);
            }
        });
        root.addView(heading, Ui.full(this, 14));
        Button station = Ui.button(this, "文件驿站", false);
        root.addView(station, Ui.full(this, 8));
        station.setOnClickListener(view -> openStation());
        stationStatus = Ui.text(this, "", 13, Ui.MUTED);
        root.addView(stationStatus, Ui.full(this, 4));

        LinearLayout folders = new LinearLayout(this);
        folderPicker = Ui.button(this, "全部记录 ▾", false);
        folderPicker.setEnabled(false);
        folders.addView(folderPicker, new LinearLayout.LayoutParams(0, -2, 1));
        folderPicker.setOnClickListener(view -> chooseFolder());
        folderManager = Ui.button(this, "管理文件夹", false);
        folderManager.setEnabled(false);
        LinearLayout.LayoutParams managerSize = new LinearLayout.LayoutParams(-2, -2);
        managerSize.setMarginStart(Ui.dp(this, 8));
        folders.addView(folderManager, managerSize);
        folderManager.setOnClickListener(view -> manageFolders());
        root.addView(folders, Ui.full(this, 8));

        LinearLayout controls = new LinearLayout(this);
        query = new EditText(this);
        query.setSingleLine(true);
        query.setHint("搜索标题或中英文正文");
        query.setTextColor(Ui.TEXT);
        query.setHintTextColor(Ui.MUTED);
        query.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        query.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH) return false;
            search();
            return true;
        });
        controls.addView(query, new LinearLayout.LayoutParams(0, -2, 1));
        Button find = Ui.button(this, "搜索", true);
        controls.addView(find, new LinearLayout.LayoutParams(-2, Ui.dp(this, 48)));
        find.setOnClickListener(view -> search());
        root.addView(controls, Ui.full(this, 8));
        status = Ui.text(this, "", 13, Ui.MUTED);
        root.addView(status, Ui.full(this, 8));
        list = new ListView(this);
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        batchActions = Ui.column(this);
        selectedCount = Ui.text(this, "", 14, Ui.TEXT);
        batchActions.addView(selectedCount, Ui.full(this, 4));
        LinearLayout actionRow = new LinearLayout(this);
        selectAll = batchButton(actionRow, "全选", view -> selectAllVisible());
        moveSelected = batchButton(actionRow, "移动", view -> moveSelection());
        deleteSelected = batchButton(actionRow, "删除", view -> confirmDeleteSelection());
        batchActions.addView(actionRow, Ui.full(this, 8));
        root.addView(batchActions);
        updateSelectionControls();
        root.setFocusableInTouchMode(true);
        root.requestFocus();
        search();
    }

    private void search() {
        String term = query.getText().toString().trim().toLowerCase(Locale.ROOT);
        String requestedFolder = folder;
        int generation = ++searchGeneration;
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
                .hideSoftInputFromWindow(query.getWindowToken(), 0);
        loading = true;
        updateSelectionControls();
        status.setText("正在查找记录…");
        work.execute(() -> {
            try {
                TranscriptCatalog.Snapshot snapshot = catalog.read();
                String selected = ALL.equals(requestedFolder) || TranscriptCatalog.UNFILED.equals(requestedFolder)
                        || snapshot.hasFolder(requestedFolder) ? requestedFolder : ALL;
                List<File> results = new ArrayList<>();
                for (File file : files.search("")) {
                    if (!ALL.equals(selected) && !selected.equals(snapshot.folder(file))) continue;
                    if (term.isEmpty() || snapshot.title(file).toLowerCase(Locale.ROOT).contains(term)
                            || files.contains(file, term)) results.add(file);
                }
                runOnUiThread(() -> {
                    if (isDestroyed() || generation != searchGeneration) return;
                    loading = false;
                    folder = selected;
                    catalogView = snapshot;
                    showResults(results, term, snapshot);
                });
            } catch (IOException e) {
                runOnUiThread(() -> {
                    if (!isDestroyed() && generation == searchGeneration) {
                        loading = false;
                        updateSelectionControls();
                        status.setText("记录读取失败，请重试");
                    }
                });
            }
        });
    }

    private void showResults(List<File> results, String term, TranscriptCatalog.Snapshot snapshot) {
        visibleRecords = results;
        visibleTerm = term;
        Set<String> visibleNames = new LinkedHashSet<>();
        for (File record : results) visibleNames.add(record.getName());
        selectedRecords.retainAll(visibleNames);
        list.clearChoices();
        list.setChoiceMode(selecting ? ListView.CHOICE_MODE_MULTIPLE : ListView.CHOICE_MODE_NONE);
        folderPicker.setText((ALL.equals(folder) ? "全部记录" : snapshot.folderName(folder)) + " ▾");
        folderPicker.setEnabled(true);
        folderManager.setEnabled(true);
        boolean selectionRows = selecting;
        int rowLayout = selectionRows ? android.R.layout.simple_list_item_multiple_choice : android.R.layout.simple_list_item_2;
        ArrayAdapter<File> adapter = new ArrayAdapter<File>(this, rowLayout,
                android.R.id.text1, results) {
            @Override public android.view.View getView(int position, android.view.View convert,
                    android.view.ViewGroup parent) {
                if (convert != null && (convert instanceof CheckedTextView) != selectionRows) convert = null;
                android.view.View row = super.getView(position, convert, parent);
                File file = getItem(position);
                String date = date(file);
                String title = snapshot.title(file);
                String category = snapshot.folderName(snapshot.folder(file));
                TextView primary = row.findViewById(android.R.id.text1);
                TextView secondary = row.findViewById(android.R.id.text2);
                primary.setTextColor(Ui.TEXT);
                String label = title.isEmpty() ? date : title;
                String detail = title.isEmpty() ? category : category + " · " + date;
                if (selectionRows) {
                    primary.setText(label + "\n" + detail);
                    ((CheckedTextView) primary).setCheckMarkTintList(android.content.res.ColorStateList.valueOf(Ui.TEXT));
                } else {
                    primary.setText(label);
                    secondary.setTextColor(Ui.MUTED);
                    secondary.setText(detail);
                }
                return row;
            }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, position, id) -> {
            if (batchBusy || loading) return;
            File record = results.get(position);
            if (selecting) {
                if (list.isItemChecked(position)) selectedRecords.add(record.getName());
                else selectedRecords.remove(record.getName());
                updateSelectionControls();
            } else open(record, term);
        });
        list.setOnItemLongClickListener((parent, view, position, id) -> {
            if (!selecting && !batchBusy && !loading) manageRecord(results.get(position));
            return true;
        });
        for (int index = 0; index < results.size(); index++) {
            list.setItemChecked(index, selectedRecords.contains(results.get(index).getName()));
        }
        updateSelectionControls();
        status.setText(results.isEmpty() ? (term.isEmpty() ? "此处暂无字幕记录" : "没有匹配记录")
            : "共 " + results.size() + " 条记录 · 长按管理");
    }

    private Button batchButton(LinearLayout row, String label, android.view.View.OnClickListener action) {
        Button button = Ui.button(this, label, false);
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(0, -2, 1);
        size.setMarginEnd(Ui.dp(this, 8));
        row.addView(button, size);
        button.setOnClickListener(action);
        return button;
    }

    private void updateSelectionControls() {
        boolean ready = !batchBusy && !loading && catalogView != null;
        batchToggle.setText(selecting ? "完成" : "批量管理");
        batchToggle.setEnabled(ready && (selecting || !visibleRecords.isEmpty()));
        batchActions.setVisibility(selecting ? android.view.View.VISIBLE : android.view.View.GONE);
        selectedCount.setText("已选 " + selectedRecords.size() + " 条 / 当前列表 " + visibleRecords.size() + " 条");
        selectAll.setText(!visibleRecords.isEmpty() && selectedRecords.size() == visibleRecords.size() ? "取消全选" : "全选");
        selectAll.setEnabled(ready && !visibleRecords.isEmpty());
        moveSelected.setEnabled(ready && !selectedRecords.isEmpty());
        deleteSelected.setEnabled(ready && !selectedRecords.isEmpty());
        folderPicker.setEnabled(ready);
        folderManager.setEnabled(ready);
        list.setEnabled(ready);
        query.setEnabled(!batchBusy);
    }

    private void endSelection() {
        if (batchBusy) return;
        selecting = false;
        selectedRecords.clear();
        if (catalogView != null) showResults(visibleRecords, visibleTerm, catalogView);
    }

    @Override public void onBackPressed() {
        if (selecting) endSelection();
        else super.onBackPressed();
    }

    private void selectAllVisible() {
        boolean allSelected = selectedRecords.size() == visibleRecords.size();
        selectedRecords.clear();
        for (int index = 0; index < visibleRecords.size(); index++) {
            if (!allSelected) selectedRecords.add(visibleRecords.get(index).getName());
            list.setItemChecked(index, !allSelected);
        }
        updateSelectionControls();
    }

    private List<File> selection() {
        List<File> records = new ArrayList<>();
        for (File record : visibleRecords) {
            if (selectedRecords.contains(record.getName())) records.add(record);
        }
        return records;
    }

    private void moveSelection() {
        List<File> records = selection();
        List<String> names = new ArrayList<>();
        List<String> ids = new ArrayList<>();
        names.add("未归类");
        ids.add(TranscriptCatalog.UNFILED);
        for (TranscriptCatalog.Folder entry : catalogView.folders()) {
            names.add(entry.name);
            ids.add(entry.id);
        }
        names.add("新建文件夹并移动…");
        new AlertDialog.Builder(this).setTitle("移动 " + records.size() + " 条记录")
            .setItems(names.toArray(new String[0]), (dialog, index) -> {
                if (index == ids.size()) {
                    enterName("新建文件夹并移动", "", "输入文件夹名称", name -> {
                        catalog.createFolderForRecords(name, records);
                    }, "已移动 " + records.size() + " 条记录", true);
                } else {
                    String destination = ids.get(index);
                    runBatch(() -> catalog.moveAll(records, destination), records.size());
                }
            }).setNegativeButton("取消", null).show();
    }

    private void runBatch(RecordChange edit, int count) {
        batchBusy = true;
        updateSelectionControls();
        work.execute(() -> {
            boolean success = false;
            try {
                edit.apply();
                success = true;
                notifyUser("已移动 " + count + " 条记录");
            } catch (IllegalArgumentException e) {
                notifyUser(e.getMessage());
            } catch (IOException e) {
                notifyUser("批量移动失败，请重试");
            }
            boolean completed = success;
            runOnUiThread(() -> {
                if (isDestroyed() || isFinishing()) return;
                batchBusy = false;
                if (completed) { selectedRecords.clear(); selecting = false; }
                search();
            });
        });
    }

    private void confirmDeleteSelection() {
        List<File> records = selection();
        new AlertDialog.Builder(this).setTitle("删除选中的 " + records.size() + " 条本机记录？")
            .setMessage("删除后无法在祺语通恢复。文件驿站副本可在驿站中单独管理。")
            .setNegativeButton("取消", null)
            .setPositiveButton("删除", (dialog, which) -> deleteSelection(records)).show();
    }

    private void deleteSelection(List<File> records) {
        batchBusy = true;
        updateSelectionControls();
        work.execute(() -> {
            Set<String> failed = new LinkedHashSet<>();
            int cleanupFailures = 0;
            for (File record : records) {
                try { files.delete(record); }
                catch (IOException e) { failed.add(record.getName()); continue; }
                if (!files.exports().deleteCached(record)) cleanupFailures++;
                try { catalog.forget(record); }
                catch (IOException e) { cleanupFailures++; }
            }
            String message = "已删除 " + (records.size() - failed.size()) + " 条记录";
            if (!failed.isEmpty()) message += "，失败 " + failed.size() + " 条，可重试";
            if (cleanupFailures > 0) message += "，部分缓存或分类信息清理失败";
            notifyUser(message);
            runOnUiThread(() -> {
                if (isDestroyed() || isFinishing()) return;
                batchBusy = false;
                selectedRecords.clear();
                selectedRecords.addAll(failed);
                selecting = !failed.isEmpty();
                search();
            });
        });
    }

    private static String date(File file) { return TranscriptFiles.date(TranscriptFiles.time(file)); }

    private String recordTitle(File file) {
        String title = catalogView.title(file);
        return title.isEmpty() ? date(file) : title;
    }

    private void chooseFolder() { showFolderChoices(null); }

    private void showFolderChoices(File record) {
        boolean moving = record != null;
        List<String> names = new ArrayList<>();
        List<String> ids = new ArrayList<>();
        if (!moving) {
            names.add("全部记录");
            ids.add(ALL);
        }
        names.add("未归类");
        ids.add(TranscriptCatalog.UNFILED);
        for (TranscriptCatalog.Folder entry : catalogView.folders()) {
            names.add(entry.name);
            ids.add(entry.id);
        }
        if (moving) names.add("新建文件夹并移动…");
        String current = moving ? catalogView.folder(record) : folder;
        new AlertDialog.Builder(this).setTitle(moving ? "移动到文件夹" : "查看文件夹")
            .setSingleChoiceItems(names.toArray(new String[0]), ids.indexOf(current), (dialog, index) -> {
                dialog.dismiss();
                if (index == ids.size()) {
                    enterName("新建文件夹并移动", "", "输入文件夹名称",
                            name -> catalog.createFolder(name, record), "记录已移动");
                    return;
                }
                String selected = ids.get(index);
                if (moving) {
                    if (!selected.equals(current)) change(() -> catalog.move(record, selected), "记录已移动");
                } else if (!selected.equals(current)) {
                    folder = selected;
                    search();
                }
            }).setNegativeButton("取消", null).show();
    }

    private void manageFolders() {
        boolean selected = catalogView.hasFolder(folder);
        String[] options = selected ? new String[]{"新建文件夹", "重命名当前文件夹", "删除当前空文件夹"}
                : new String[]{"新建文件夹"};
        String current = folder;
        new AlertDialog.Builder(this).setTitle("管理文件夹").setItems(options, (dialog, index) -> {
            if (index == 0) {
                enterName("新建文件夹", "", "输入文件夹名称", name -> catalog.createFolder(name, null), "文件夹已创建");
            } else if (index == 1) {
                enterName("重命名文件夹", catalogView.folderName(current), "输入文件夹名称",
                        name -> catalog.renameFolder(current, name), "文件夹已重命名");
            } else {
                new AlertDialog.Builder(this).setTitle("删除空文件夹？")
                    .setMessage(catalogView.folderName(current))
                    .setNegativeButton("取消", null)
                    .setPositiveButton("删除", (confirm, which) ->
                            change(() -> catalog.removeFolder(current, files), "文件夹已删除"))
                    .show();
            }
        }).setNegativeButton("关闭", null).show();
    }

    private void manageRecord(File file) {
        new AlertDialog.Builder(this).setTitle(recordTitle(file))
            .setItems(new String[]{"移动到文件夹", "重命名", "导出 TXT", "删除记录"}, (dialog, index) -> {
                switch (index) {
                    case 0: showFolderChoices(file); break;
                    case 1:
                        enterName("重命名记录", catalogView.title(file), "留空恢复日期标题",
                                name -> catalog.rename(file, name), "标题已保存");
                        break;
                    case 2: requestExport(file); break;
                    case 3: confirmDelete(file); break;
                }
            }).setNegativeButton("关闭", null).show();
    }

    private interface NameChange { void apply(String name) throws IOException; }
    private interface RecordChange { void apply() throws IOException; }

    private void enterName(String title, String current, String hint, NameChange edit, String success) {
        enterName(title, current, hint, edit, success, false);
    }

    private void enterName(String title, String current, String hint, NameChange edit, String success, boolean batch) {
        EditText name = new EditText(this);
        name.setSingleLine(true);
        name.setHint(hint);
        name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(60)});
        name.setText(current);
        name.setSelection(name.length());
        LinearLayout field = Ui.column(this);
        int padding = Ui.dp(this, 20);
        field.setPadding(padding, 0, padding, 0);
        field.addView(name);
        new AlertDialog.Builder(this).setTitle(title).setView(field).setNegativeButton("取消", null)
            .setPositiveButton("保存", (dialog, which) -> {
                String value = name.getText().toString();
                if (batch) runBatch(() -> edit.apply(value), selectedRecords.size());
                else change(() -> edit.apply(value), success);
            }).show();
    }

    private void change(RecordChange edit, String success) {
        work.execute(() -> {
            try {
                edit.apply();
                notifyUser(success);
            } catch (IllegalArgumentException e) {
                notifyUser(e.getMessage());
            } catch (IOException e) {
                notifyUser("未能完成操作，请重试");
            }
            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed()) search();
            });
        });
    }

    private void open(File file, String term) {
        work.execute(() -> {
            try {
                String text = preview(files.read(file), term);
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    ScrollView scroll = new ScrollView(this);
                    TextView content = Ui.text(this, text, 16, Ui.TEXT);
                    int inset = Ui.dp(this, 16);
                    content.setPadding(inset, inset, inset, inset);
                    content.setTextIsSelectable(true);
                    scroll.addView(content);
                    new AlertDialog.Builder(this).setTitle(recordTitle(file)).setView(scroll)
                            .setNeutralButton("管理", (dialog, which) -> manageRecord(file))
                            .setNegativeButton("关闭", null)
                            .setPositiveButton("导出 TXT", (dialog, which) -> requestExport(file)).show();
                });
            } catch (IOException e) { notifyUser("无法打开记录"); }
        });
    }

    private static String preview(String text, String query) {
        if (text.length() <= PREVIEW_LIMIT) return text;
        String term = query.trim().toLowerCase(Locale.ROOT);
        int hit = term.isEmpty() ? 0 : text.toLowerCase(Locale.ROOT).indexOf(term);
        int start = Math.max(0, Math.min(hit - 250, text.length() - PREVIEW_LIMIT));
        if (Character.isLowSurrogate(text.charAt(start)) && start > 0) start--;
        int end = Math.min(text.length(), start + PREVIEW_LIMIT);
        if (end < text.length() && Character.isHighSurrogate(text.charAt(end - 1))) end--;
        return "记录较长，此处显示部分文字。导出 TXT 可查看全文。\n\n" + text.substring(start, end);
    }

    private void confirmDelete(File file) {
        new AlertDialog.Builder(this).setTitle("删除这条本机记录？")
            .setMessage(recordTitle(file) + "\n删除后无法在祺语通恢复。文件驿站副本可在驿站中单独管理。")
            .setNegativeButton("取消", null)
            .setPositiveButton("删除", (dialog, which) -> change(() -> {
                files.delete(file);
                if (!files.exports().deleteCached(file)) notifyUser("记录已删除，导出缓存清理失败");
                try {
                    catalog.forget(file);
                } catch (IOException e) {
                    notifyUser("记录已删除，分类信息清理失败");
                }
            }, "记录已删除")).show();
    }

    private void openStation() {
        if (StationCopies.linkedFolder(this) == null) {
            new AlertDialog.Builder(this).setTitle("连接文件驿站")
                .setMessage("请选择设备上的「文件驿站」目录并允许访问。祺语通会自动按天打包同步，并在校验后整理旧的记录散文件。日常在祺语通的「记录」内阅读。")
                .setNegativeButton("取消", null).setPositiveButton("选择文件夹", (dialog, which) -> chooseStation())
                .show();
            return;
        }
        new AlertDialog.Builder(this).setTitle("文件驿站")
            .setMessage("每天自动维护一个 ZIP 记录包，存入「文件驿站 / 祺语通」，里面包含日期流水命名的 PDF 和 TXT。电脑解压后即可查看。原有记录散文件在打包并校验后自动整理。\n\n"+StationCopies.lastStatus(this))
            .setNegativeButton("关闭", null)
            .setNeutralButton("重新授权", (dialog, which) -> chooseStation())
            .setPositiveButton("同步全部", (dialog, which) -> syncStation())
            .show();
    }

    private void chooseStation() {
        Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        if (Build.VERSION.SDK_INT >= 26) picker.putExtra(DocumentsContract.EXTRA_INITIAL_URI, StationCopies.initialFolder());
        try { startActivityForResult(picker, SELECT_STATION); }
        catch (android.content.ActivityNotFoundException e) { notifyUser("系统未提供文件夹选择界面"); }
    }

    private void syncStation() {
        stationStatus.setText("正在自动归档并整理旧记录…");
        StationCopies.syncAll(this, message -> runOnUiThread(() -> {
            if (!isDestroyed() && !isFinishing()) stationStatus.setText(message);
        }));
    }

    @Override protected void onResume() {
        super.onResume();
        getSharedPreferences("station_copies",MODE_PRIVATE).registerOnSharedPreferenceChangeListener(stationUpdates);
        refreshStationStatus();
        if(StationCopies.linkedFolder(this)!=null) syncStation();
    }

    private void refreshStationStatus() {
        String saved = StationCopies.lastStatus(this);
        stationStatus.setText(!saved.isEmpty() ? saved : StationCopies.linkedFolder(this) == null
            ? "授权后按天自动打包同步到文件驿站 / 祺语通" : "已连接 · 自动归档并整理记录");
    }

    @Override protected void onPause() {
        getSharedPreferences("station_copies",MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(stationUpdates);
        super.onPause();
    }

    private void requestExport(File file) {
        String name;
        try {name=files.exports().baseName(file,java.util.Collections.emptySet())+".txt";}
        catch(IOException e) {notifyUser("生成文件名失败，请重试");return;}
        Intent picker = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("text/plain").putExtra(Intent.EXTRA_TITLE, name);
        pendingExport = file;
        try { startActivityForResult(picker, EXPORT); }
        catch (android.content.ActivityNotFoundException e) {
            pendingExport = null;
            notifyUser("当前系统未提供文件保存界面");
        }
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("selecting", selecting);
        state.putStringArrayList("selectedRecords", new ArrayList<>(selectedRecords));
        state.putString("folder", folder);
        if (pendingExport != null) state.putString("export", pendingExport.getName());
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == SELECT_STATION) {
            if (result != RESULT_OK || data == null) return;
            Uri tree = data.getData();
            if (!StationCopies.isStation(getContentResolver(),tree)) {
                notifyUser("请选择设备上的「文件驿站」文件夹");
                return;
            }
            int access = Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
            try {
                getContentResolver().takePersistableUriPermission(tree, access);
                StationCopies.link(this, tree);
                syncStation();
            } catch (SecurityException e) { notifyUser("文件驿站授权失败，请重新选择"); }
            return;
        }
        if (request != EXPORT) return;
        File file = pendingExport;
        pendingExport = null;
        if (file == null || result != RESULT_OK || data == null || data.getData() == null) return;
        Uri destination = data.getData();
        work.execute(() -> {
            try (InputStream input = new FileInputStream(files.exports().text(files,file));
                 OutputStream output = getContentResolver().openOutputStream(destination, "wt")) {
                if (output == null) throw new IOException();
                byte[] block = new byte[8192];
                for (int count; (count = input.read(block)) != -1;) output.write(block, 0, count);
            } catch (IOException | SecurityException e) {
                notifyUser("导出失败，请重试");
                return;
            }
            notifyUser("TXT 已导出");
        });
    }

    private void notifyUser(String message) {
        runOnUiThread(() -> {
            if (!isDestroyed() && !isFinishing()) Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        });
    }

    @Override protected void onDestroy() { work.shutdown(); super.onDestroy(); }
}
