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
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 불러온 좌표 목록. 항목을 누르면 즉시 그 위치로 GPS 고정 */
public class PointListActivity extends Activity {
    private static final int REQ_OPEN = 7, REQ_SAVE = 8;
    private static final int M_EXPORT = 1, M_DEL_GROUP = 2, M_DEL_ALL = 3, M_HELP = 4;

    private final List<Point> shown = new ArrayList<>();
    private Adapter adapter;
    private EditText etSearch;
    private LinearLayout chips;
    private TextView tvCount;
    private View empty;
    private ListView list;
    private String group = null;            // null = 전체
    private List<Point> pendingSave;         // 파일 저장 대기 중인 목록

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setTitle("좌표 목록");
        if (getActionBar() != null) getActionBar().setDisplayHomeAsUpEnabled(true);
        setContentView(R.layout.activity_list);
        etSearch = findViewById(R.id.etSearch);
        chips = findViewById(R.id.chips);
        tvCount = findViewById(R.id.tvCount);
        empty = findViewById(R.id.empty);
        list = findViewById(R.id.list);
        adapter = new Adapter();
        list.setAdapter(adapter);

        findViewById(R.id.btnImport).setOnClickListener(v -> pickFile());
        findViewById(R.id.btnExport).setOnClickListener(v -> exportMenu());
        etSearch.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { filter(); }
            public void afterTextChanged(Editable s) { }
        });
        list.setOnItemClickListener((p, v, pos, id) -> select(shown.get(pos)));
        list.setOnItemLongClickListener((p, v, pos, id) -> { itemMenu(shown.get(pos)); return true; });

        refreshGroups();
        handleIncoming(getIntent());
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); handleIncoming(i); }
    @Override protected void onResume() { super.onResume(); adapter.notifyDataSetChanged(); }

    // ───────────── 상단 메뉴 ─────────────
    @Override public boolean onCreateOptionsMenu(Menu m) {
        m.add(0, M_DEL_GROUP, 1, "선택한 그룹 삭제");
        m.add(0, M_DEL_ALL, 2, "전체 삭제");
        m.add(0, M_HELP, 3, "파일 형식 도움말");
        m.add(0, M_EXPORT, 4, "목록 내보내기");
        return true;
    }

    @Override public boolean onOptionsItemSelected(MenuItem it) {
        switch (it.getItemId()) {
            case android.R.id.home: finish(); return true;
            case M_EXPORT: exportMenu(); return true;
            case M_DEL_GROUP:
                if (group == null) { toast("위 그룹 버튼에서 삭제할 파일을 먼저 고르세요"); return true; }
                confirm("'" + group + "' 의 좌표를 모두 삭제할까요?", () -> { PointStore.removeGroup(this, group); group = null; refreshGroups(); });
                return true;
            case M_DEL_ALL:
                confirm("모든 좌표를 삭제할까요?\n(필요하면 먼저 [내보내기]로 백업하세요)", () -> { PointStore.clear(this); refreshGroups(); });
                return true;
            case M_HELP: showHelp(); return true;
        }
        return super.onOptionsItemSelected(it);
    }

    // ───────────── 내보내기 ─────────────
    private void exportMenu() {
        List<Point> all = PointStore.all(this);
        if (all.isEmpty()) { toast("내보낼 좌표가 없습니다"); return; }
        boolean filtered = shown.size() != all.size();
        if (filtered) {
            String[] scope = {"지금 보이는 " + shown.size() + "개", "전체 " + all.size() + "개"};
            new AlertDialog.Builder(this).setTitle("무엇을 내보낼까요?")
                    .setItems(scope, (d, w) -> exportHow(w == 0 ? new ArrayList<>(shown) : new ArrayList<>(all),
                            w == 0 && group != null ? group : "전체"))
                    .show();
        } else exportHow(new ArrayList<>(all), group != null ? group : "전체");
    }

    private void exportHow(List<Point> pts, String label) {
        String[] how = {"카톡 · 메시지 등으로 공유", "휴대폰에 파일로 저장", "텍스트로 복사"};
        new AlertDialog.Builder(this).setTitle(pts.size() + "개 좌표 내보내기")
                .setItems(how, (d, w) -> {
                    if (w == 0) shareFile(pts, label);
                    else if (w == 1) saveFile(pts, label);
                    else {
                        ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE))
                                .setPrimaryClip(ClipData.newPlainText("좌표목록", PointExporter.toText(pts)));
                        toast("복사했어요. 메모장·카톡에 붙여넣기 하세요");
                    }
                }).show();
    }

    private void shareFile(List<Point> pts, String label) {
        try {
            File f = PointExporter.writeShareFile(this, pts, label);
            Uri u = ExportProvider.uriFor(f);
            Intent s = new Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_STREAM, u)
                    .putExtra(Intent.EXTRA_SUBJECT, f.getName())
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            s.setClipData(ClipData.newRawUri(f.getName(), u));
            startActivity(Intent.createChooser(s, "좌표목록 공유"));
        } catch (Exception e) { toast("공유 실패: " + e.getMessage()); }
    }

    private void saveFile(List<Point> pts, String label) {
        pendingSave = pts;
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("text/plain").putExtra(Intent.EXTRA_TITLE, PointExporter.fileName(label));
        startActivityForResult(i, REQ_SAVE);
    }

    // ───────────── 불러오기 ─────────────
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
        setIntent(new Intent());   // 화면 회전 등으로 중복 처리 방지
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
        if (rc != RESULT_OK || data == null) return;
        if (rq == REQ_OPEN) {
            if (data.getClipData() != null) {
                ClipData cd = data.getClipData();
                for (int k = 0; k < cd.getItemCount(); k++) importUri(cd.getItemAt(k).getUri());
            } else if (data.getData() != null) importUri(data.getData());
        } else if (rq == REQ_SAVE && data.getData() != null && pendingSave != null) {
            try (OutputStream out = getContentResolver().openOutputStream(data.getData(), "wt")) {
                out.write(PointExporter.toText(pendingSave).getBytes(StandardCharsets.UTF_8));
                toast(pendingSave.size() + "개 좌표를 저장했어요");
            } catch (Exception e) { toast("저장 실패: " + e.getMessage()); }
            pendingSave = null;
        }
    }

    private void importUri(Uri u) {
        try (InputStream in = getContentResolver().openInputStream(u)) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192]; int r;
            while ((r = in.read(buf)) > 0) bo.write(buf, 0, r);
            importText(decode(bo.toByteArray()), displayName(u));
        } catch (Exception e) {
            toast("파일을 읽을 수 없습니다: " + e.getMessage());
        }
    }

    private void importText(String text, String fileName) {
        List<Point> pts = CoordParser.parse(text, fileName);
        if (pts.isEmpty()) {
            new AlertDialog.Builder(this).setTitle("좌표를 찾지 못했습니다")
                    .setMessage("파일 형식 예시 (한 줄에 하나):\n\n양양대치-b5    38.123456 128.123456\n양양대치-b6,38.124,128.125\n\nKML / GPX 파일도 지원합니다.")
                    .setPositiveButton("확인", null).show();
            return;
        }
        // 내보내기 파일처럼 그룹이 여러 개 들어 있으면 그룹별로 나눠서 저장
        Map<String, List<Point>> byGroup = new LinkedHashMap<>();
        for (Point p : pts) {
            List<Point> l = byGroup.get(p.group);
            if (l == null) byGroup.put(p.group, l = new ArrayList<>());
            l.add(p);
        }
        for (Map.Entry<String, List<Point>> e : byGroup.entrySet()) PointStore.replaceGroup(this, e.getKey(), e.getValue());
        group = byGroup.size() == 1 ? byGroup.keySet().iterator().next() : null;
        refreshGroups();
        toast(byGroup.size() > 1 ? byGroup.size() + "개 그룹, " + pts.size() + "개 좌표를 불러왔어요"
                : "'" + fileName + "'에서 " + pts.size() + "개 좌표를 불러왔어요");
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

    // ───────────── 목록 / 필터 ─────────────
    private void refreshGroups() {
        List<String> gs = PointStore.groups(this);
        if (group != null && !gs.contains(group)) group = null;
        chips.removeAllViews();
        addChip("전체 " + PointStore.all(this).size(), null);
        for (String g : gs) addChip(g, g);
        filter();
    }

    private void addChip(String label, String g) {
        float d = getResources().getDisplayMetrics().density;
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(13);
        t.setMaxWidth((int) (200 * d));
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        t.setTextColor(getColorStateList(R.color.chip_text));
        t.setBackgroundResource(R.drawable.chip_bg);
        t.setPadding((int) (14 * d), (int) (8 * d), (int) (14 * d), (int) (8 * d));
        t.setSelected(g == null ? group == null : g.equals(group));
        t.setOnClickListener(v -> { group = g; refreshGroups(); });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMarginEnd((int) (8 * d));
        chips.addView(t, lp);
    }

    private void filter() {
        String q = etSearch.getText().toString().trim().toLowerCase(Locale.ROOT);
        shown.clear();
        for (Point p : PointStore.all(this)) {
            if (group != null && !group.equals(p.group)) continue;
            if (!q.isEmpty() && !p.name.toLowerCase(Locale.ROOT).contains(q)) continue;
            shown.add(p);
        }
        int total = PointStore.all(this).size();
        tvCount.setText(shown.size() + "개  ·  누르면 지도에서 보기 · 길게 누르면 메뉴");
        tvCount.setVisibility(total == 0 ? View.GONE : View.VISIBLE);
        empty.setVisibility(total == 0 ? View.VISIBLE : View.GONE);
        list.setVisibility(total == 0 ? View.GONE : View.VISIBLE);
        adapter.notifyDataSetChanged();
    }

    /** 목록에서 누르기: 지도에서 그 위치를 보여주고 선택만 한다 (고정은 메인의 버튼으로) */
    private void select(Point p) {
        startActivity(new Intent(this, MainActivity.class)
                .putExtra(MainActivity.EXTRA_PICK_LAT, p.lat)
                .putExtra(MainActivity.EXTRA_PICK_LON, p.lon)
                .putExtra(MainActivity.EXTRA_PICK_NAME, p.name)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
    }

    /** 길게 누르기 메뉴의 '바로 고정' */
    private void fixNow(Point p) {
        if (!MainActivity.ensureReady(this)) return;
        MockLocationService.start(this, p.lat, p.lon, p.name);
        toast(p.name + " 위치로 고정했어요");
        select(p);
    }

    private void itemMenu(Point p) {
        String[] opts = {"지도에서 보기", "바로 고정하기", "좌표 복사", "이 좌표 공유", "이름 변경", "즐겨찾기에 추가", "삭제"};
        new AlertDialog.Builder(this).setTitle(p.name).setItems(opts, (d, w) -> {
            switch (w) {
                case 0: select(p); break;
                case 1: fixNow(p); break;
                case 2:
                    ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("coord", p.coordText()));
                    toast("복사됨: " + p.coordText());
                    break;
                case 3:
                    String txt = p.name + "\n" + p.coordText() + "\nhttps://www.google.com/maps?q="
                            + String.format(Locale.US, "%.6f,%.6f", p.lat, p.lon);
                    startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain")
                            .putExtra(Intent.EXTRA_TEXT, txt), "좌표 공유"));
                    break;
                case 4:
                    EditText et = new EditText(this); et.setText(p.name);
                    FrameLayout box = new FrameLayout(this);
                    int pad = (int) (20 * getResources().getDisplayMetrics().density);
                    box.setPadding(pad, pad / 2, pad, 0); box.addView(et);
                    new AlertDialog.Builder(this).setTitle("이름 변경").setView(box)
                            .setPositiveButton("저장", (d2, w2) -> { p.name = et.getText().toString().trim(); PointStore.save(this); filter(); })
                            .setNegativeButton("취소", null).show();
                    break;
                case 5:
                    PointStore.add(this, new Point(p.name, p.lat, p.lon, PointStore.FAV));
                    refreshGroups();
                    toast("즐겨찾기에 추가했어요");
                    break;
                case 6:
                    PointStore.remove(this, p); refreshGroups(); break;
            }
        }).show();
    }

    private void showHelp() {
        new AlertDialog.Builder(this).setTitle("지원 파일 형식").setMessage(
                "■ 텍스트(.txt) / CSV(.csv)\n한 줄에 '이름 위도 경도' (공백·탭·쉼표 구분)\n\n" +
                "양양대치-b5    38.123456 128.123456\n양양대치-b6,38.124000,128.125000\n38.1250 128.1260 양양대치-b7\n\n" +
                "• 이름에 숫자가 있어도 됩니다\n• 위도/경도 순서가 바뀌어도 자동 인식\n• 도분초 38°07'24\"N 128°33'12\"E 지원\n" +
                "• 한글 인코딩(UTF-8, EUC-KR) 자동 인식\n• # 으로 시작하는 줄은 무시\n\n" +
                "■ 구글어스 KML, GPX 웨이포인트 지원\n\n" +
                "■ 내보내기\n아래 [목록 내보내기] 버튼으로 목록을 파일로 내보내 카톡으로 보낼 수 있어요. " +
                "받은 사람이 그 파일을 핀포인트 GPS로 열면 그룹까지 그대로 들어갑니다.\n\n" +
                "같은 파일 이름(그룹)으로 다시 불러오면 기존 목록이 새 내용으로 교체됩니다.")
                .setPositiveButton("확인", null).show();
    }

    private void confirm(String msg, Runnable r) {
        new AlertDialog.Builder(this).setMessage(msg).setPositiveButton("삭제", (d, w) -> r.run())
                .setNegativeButton("취소", null).show();
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    private class Adapter extends BaseAdapter {
        public int getCount() { return shown.size(); }
        public Object getItem(int i) { return shown.get(i); }
        public long getItemId(int i) { return i; }
        public View getView(int i, View v, ViewGroup parent) {
            if (v == null) v = getLayoutInflater().inflate(R.layout.item_point, parent, false);
            Point p = shown.get(i);
            ((TextView) v.findViewById(R.id.tvName)).setText(p.name);
            ((TextView) v.findViewById(R.id.tvSub)).setText(p.coordText());
            TextView g = v.findViewById(R.id.tvGroup);
            g.setText(p.group);
            g.setVisibility(group == null ? View.VISIBLE : View.GONE);
            ((android.widget.ImageView) v.findViewById(R.id.ivIcon))
                    .setImageResource(PointStore.FAV.equals(p.group) ? R.drawable.ic_star : R.drawable.ic_place);
            boolean active = MockLocationService.running
                    && Math.abs(MockLocationService.lat - p.lat) < 1e-7 && Math.abs(MockLocationService.lon - p.lon) < 1e-7;
            v.findViewById(R.id.tvActive).setVisibility(active ? View.VISIBLE : View.GONE);
            v.findViewById(R.id.ivChevron).setVisibility(active ? View.GONE : View.VISIBLE);
            return v;
        }
    }
}
