package com.pinpoint.gps;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** 불러온 좌표 목록. 항목을 누르면 즉시 그 위치로 GPS 고정 */
public class PointListActivity extends Activity {
    private static final int REQ_OPEN = 7;
    private static final String ALL = "전체";

    private final List<Point> shown = new ArrayList<>();
    private Adapter adapter;
    private EditText etSearch;
    private Spinner spGroup;
    private TextView tvCount, tvEmpty;
    private ListView list;
    private String group = ALL;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_list);
        etSearch = findViewById(R.id.etSearch);
        spGroup = findViewById(R.id.spGroup);
        tvCount = findViewById(R.id.tvCount);
        tvEmpty = findViewById(R.id.tvEmpty);
        list = findViewById(R.id.list);
        adapter = new Adapter();
        list.setAdapter(adapter);

        findViewById(R.id.btnImport).setOnClickListener(v -> pickFile());
        findViewById(R.id.btnMenu).setOnClickListener(v -> manageMenu());
        etSearch.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { filter(); }
            public void afterTextChanged(Editable s) { }
        });
        spGroup.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                group = (String) p.getItemAtPosition(pos); filter();
            }
            @Override public void onNothingSelected(AdapterView<?> p) { }
        });
        list.setOnItemClickListener((p, v, pos, id) -> select(shown.get(pos)));
        list.setOnItemLongClickListener((p, v, pos, id) -> { itemMenu(shown.get(pos)); return true; });

        refreshGroups();
        handleIncoming(getIntent());
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); handleIncoming(i); }

    @Override protected void onResume() { super.onResume(); adapter.notifyDataSetChanged(); }

    /** 다른 앱(파일관리자, 카톡, 메일 등)에서 열기/공유로 들어온 파일 처리 */
    private void handleIncoming(Intent i) {
        if (i == null) return;
        Uri u = null;
        if (Intent.ACTION_VIEW.equals(i.getAction())) u = i.getData();
        else if (Intent.ACTION_SEND.equals(i.getAction())) {
            u = i.getParcelableExtra(Intent.EXTRA_STREAM);
            if (u == null) {
                String txt = i.getStringExtra(Intent.EXTRA_TEXT);
                if (txt != null) { importText(txt, "공유된 텍스트"); return; }
            }
        }
        if (u != null) importUri(u);
    }

    private void pickFile() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"text/*", "application/csv", "application/octet-stream",
                "application/vnd.google-earth.kml+xml", "application/gpx+xml", "application/xml"});
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        startActivityForResult(i, REQ_OPEN);
    }

    @Override protected void onActivityResult(int rq, int rc, Intent data) {
        super.onActivityResult(rq, rc, data);
        if (rq != REQ_OPEN || rc != RESULT_OK || data == null) return;
        if (data.getClipData() != null) {
            ClipData cd = data.getClipData();
            for (int k = 0; k < cd.getItemCount(); k++) importUri(cd.getItemAt(k).getUri());
        } else if (data.getData() != null) importUri(data.getData());
    }

    private void importUri(Uri u) {
        try (InputStream in = getContentResolver().openInputStream(u)) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192]; int r;
            while ((r = in.read(buf)) > 0) bo.write(buf, 0, r);
            importText(decode(bo.toByteArray()), displayName(u));
        } catch (Exception e) {
            Toast.makeText(this, "파일을 읽을 수 없습니다: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void importText(String text, String groupName) {
        List<Point> pts = CoordParser.parse(text, groupName);
        if (pts.isEmpty()) {
            new AlertDialog.Builder(this).setTitle("좌표를 찾지 못했습니다")
                    .setMessage("파일 형식 예시 (한 줄에 하나):\n\n양양대치-b5    38.123456 128.123456\n양양대치-b6,38.124,128.125\n\nKML / GPX 파일도 지원합니다.")
                    .setPositiveButton("확인", null).show();
            return;
        }
        PointStore.replaceGroup(this, groupName, pts);
        refreshGroups();
        selectGroup(groupName);
        Toast.makeText(this, "'" + groupName + "'에서 " + pts.size() + "개 좌표를 불러왔습니다", Toast.LENGTH_LONG).show();
    }

    /** UTF-8 우선, 실패하면 한글 윈도우 인코딩(CP949/EUC-KR)으로 읽기 */
    static String decode(byte[] b) {
        try {
            return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(b)).toString();
        } catch (CharacterCodingException e) {
            for (String cs : new String[]{"x-windows-949", "MS949", "EUC-KR"}) {
                try { return new String(b, Charset.forName(cs)); } catch (Exception ignored) { }
            }
            return new String(b, StandardCharsets.ISO_8859_1);
        }
    }

    private String displayName(Uri u) {
        String n = null;
        try (Cursor c = getContentResolver().query(u, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) n = c.getString(0);
        } catch (Exception ignored) { }
        if (n == null) n = u.getLastPathSegment();
        if (n == null) n = "불러온 파일";
        return n;
    }

    private void refreshGroups() {
        List<String> g = new ArrayList<>();
        g.add(ALL);
        g.addAll(PointStore.groups(this));
        ArrayAdapter<String> ad = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, g);
        ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spGroup.setAdapter(ad);
        if (!g.contains(group)) group = ALL;
        spGroup.setSelection(g.indexOf(group));
        filter();
    }

    private void selectGroup(String g) {
        ArrayAdapter<?> ad = (ArrayAdapter<?>) spGroup.getAdapter();
        for (int k = 0; k < ad.getCount(); k++) if (g.equals(ad.getItem(k))) { spGroup.setSelection(k); group = g; }
        filter();
    }

    private void filter() {
        String q = etSearch.getText().toString().trim().toLowerCase(Locale.ROOT);
        shown.clear();
        for (Point p : PointStore.all(this)) {
            if (!ALL.equals(group) && !group.equals(p.group)) continue;
            if (!q.isEmpty() && !p.name.toLowerCase(Locale.ROOT).contains(q)) continue;
            shown.add(p);
        }
        int total = PointStore.all(this).size();
        tvCount.setText(shown.size() + "개 표시 / 전체 " + total + "개   ·  누르면 바로 고정, 길게 누르면 메뉴");
        tvEmpty.setVisibility(total == 0 ? View.VISIBLE : View.GONE);
        list.setVisibility(total == 0 ? View.GONE : View.VISIBLE);
        adapter.notifyDataSetChanged();
    }

    private void select(Point p) {
        if (!MainActivity.ensureReady(this)) return;
        MockLocationService.start(this, p.lat, p.lon, p.name);
        Toast.makeText(this, "📍 " + p.name + " 위치로 고정", Toast.LENGTH_SHORT).show();
        startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
    }

    private void itemMenu(Point p) {
        String[] opts = {"이 위치로 고정", "좌표 복사", "이름 변경", "즐겨찾기에 추가", "삭제"};
        new AlertDialog.Builder(this).setTitle(p.name).setItems(opts, (d, w) -> {
            switch (w) {
                case 0: select(p); break;
                case 1:
                    ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("coord", p.coordText()));
                    Toast.makeText(this, "복사됨: " + p.coordText(), Toast.LENGTH_SHORT).show();
                    break;
                case 2:
                    EditText et = new EditText(this); et.setText(p.name);
                    new AlertDialog.Builder(this).setTitle("이름 변경").setView(et)
                            .setPositiveButton("저장", (d2, w2) -> { p.name = et.getText().toString().trim(); PointStore.save(this); filter(); })
                            .setNegativeButton("취소", null).show();
                    break;
                case 3:
                    PointStore.add(this, new Point(p.name, p.lat, p.lon, PointStore.FAV));
                    refreshGroups();
                    break;
                case 4:
                    PointStore.remove(this, p); refreshGroups(); break;
            }
        }).show();
    }

    private void manageMenu() {
        String[] opts = {"현재 그룹(파일) 삭제", "전체 삭제", "파일 형식 도움말"};
        new AlertDialog.Builder(this).setItems(opts, (d, w) -> {
            if (w == 0) {
                if (ALL.equals(group)) { Toast.makeText(this, "위 목록에서 삭제할 파일을 먼저 고르세요", Toast.LENGTH_SHORT).show(); return; }
                confirm("'" + group + "' 의 좌표를 모두 삭제할까요?", () -> { PointStore.removeGroup(this, group); group = ALL; refreshGroups(); });
            } else if (w == 1) {
                confirm("모든 좌표를 삭제할까요?", () -> { PointStore.clear(this); refreshGroups(); });
            } else {
                new AlertDialog.Builder(this).setTitle("지원 파일 형식").setMessage(
                        "■ 텍스트(.txt) / CSV(.csv)\n한 줄에 '이름 위도 경도' (공백·탭·쉼표 구분)\n\n" +
                        "양양대치-b5    38.123456 128.123456\n양양대치-b6,38.124000,128.125000\n38.1250 128.1260 양양대치-b7\n\n" +
                        "• 이름에 숫자가 있어도 됩니다\n• 위도/경도 순서가 바뀌어도 자동 인식\n• 도분초 38°07'24\"N 128°33'12\"E 지원\n" +
                        "• 한글 인코딩(UTF-8, EUC-KR) 자동 인식\n• # 으로 시작하는 줄은 무시\n\n" +
                        "■ 구글어스 KML, GPX 웨이포인트 지원\n\n" +
                        "같은 파일 이름으로 다시 불러오면 기존 목록이 새 내용으로 교체됩니다.\n" +
                        "파일관리자·카카오톡에서 파일을 '다른 앱으로 열기/공유' → 이 앱을 선택해도 바로 불러옵니다.")
                        .setPositiveButton("확인", null).show();
            }
        }).show();
    }

    private void confirm(String msg, Runnable r) {
        new AlertDialog.Builder(this).setMessage(msg).setPositiveButton("삭제", (d, w) -> r.run())
                .setNegativeButton("취소", null).show();
    }

    private class Adapter extends BaseAdapter {
        public int getCount() { return shown.size(); }
        public Object getItem(int i) { return shown.get(i); }
        public long getItemId(int i) { return i; }
        public View getView(int i, View v, ViewGroup parent) {
            if (v == null) v = getLayoutInflater().inflate(R.layout.item_point, parent, false);
            Point p = shown.get(i);
            ((TextView) v.findViewById(R.id.tvName)).setText(p.name);
            ((TextView) v.findViewById(R.id.tvSub)).setText(p.coordText() + "   ·  " + p.group);
            boolean active = MockLocationService.running
                    && Math.abs(MockLocationService.lat - p.lat) < 1e-7 && Math.abs(MockLocationService.lon - p.lon) < 1e-7;
            v.findViewById(R.id.tvActive).setVisibility(active ? View.VISIBLE : View.GONE);
            return v;
        }
    }
}
