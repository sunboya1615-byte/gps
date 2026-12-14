package com.pinpoint.gps;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import org.osmdroid.config.Configuration;
import org.osmdroid.events.MapEventsReceiver;
import org.osmdroid.tileprovider.tilesource.TileSourceFactory;
import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.MapView;
import org.osmdroid.views.overlay.MapEventsOverlay;
import org.osmdroid.views.overlay.Marker;

import java.util.Locale;

public class MainActivity extends Activity {
    private MapView map;
    private Marker mockMarker, targetMarker;
    private TextView tvStatus, tvTarget;
    private EditText etCoord;
    private Button btnSetupWarn;
    private GeoPoint target;
    private String targetName = "";
    private boolean followMock = true;

    private final BroadcastReceiver stateRx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { refreshState(); }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Configuration.getInstance().load(this, PreferenceManager.getDefaultSharedPreferences(this));
        Configuration.getInstance().setUserAgentValue(getPackageName());
        setContentView(R.layout.activity_main);

        map = findViewById(R.id.map);
        tvStatus = findViewById(R.id.tvStatus);
        tvTarget = findViewById(R.id.tvTarget);
        etCoord = findViewById(R.id.etCoord);
        btnSetupWarn = findViewById(R.id.btnSetupWarn);

        map.setTileSource(TileSourceFactory.MAPNIK);
        map.setMultiTouchControls(true);
        map.getController().setZoom(16.0);
        GeoPoint last = new GeoPoint(Prefs.lat(this), Prefs.lon(this));
        map.getController().setCenter(last);

        mockMarker = new Marker(map);
        mockMarker.setIcon(getDrawable(R.drawable.ic_pin));
        mockMarker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM);
        mockMarker.setTitle("현재 고정 위치");
        targetMarker = new Marker(map);
        targetMarker.setIcon(getDrawable(R.drawable.ic_target));
        targetMarker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM);
        targetMarker.setTitle("선택한 위치");

        map.getOverlays().add(new MapEventsOverlay(new MapEventsReceiver() {
            @Override public boolean singleTapConfirmedHelper(GeoPoint p) { setTarget(p, ""); return true; }
            @Override public boolean longPressHelper(GeoPoint p) { setTarget(p, ""); startAtTarget(); return true; }
        }));
        map.setOnTouchListener((v, e) -> { followMock = false; return false; });

        findViewById(R.id.btnGo).setOnClickListener(v -> applyTyped());
        etCoord.setOnEditorActionListener((v, a, e) -> { if (a == EditorInfo.IME_ACTION_GO) { applyTyped(); return true; } return false; });
        findViewById(R.id.btnStart).setOnClickListener(v -> startAtTarget());
        findViewById(R.id.btnStop).setOnClickListener(v -> MockLocationService.stop(this));
        findViewById(R.id.btnList).setOnClickListener(v -> startActivity(new Intent(this, PointListActivity.class)));
        findViewById(R.id.btnFav).setOnClickListener(v -> saveFavorite());
        findViewById(R.id.btnJoy).setOnClickListener(v -> toggleJoystick());
        findViewById(R.id.btnGuide).setOnClickListener(v -> startActivity(new Intent(this, SetupGuideActivity.class)));
        btnSetupWarn.setOnClickListener(v -> startActivity(new Intent(this, SetupGuideActivity.class)));
        findViewById(R.id.btnUpdate).setOnClickListener(v -> startActivity(new Intent(this, UpdateActivity.class)));

        Spinner sp = findViewById(R.id.spSpeed);
        ArrayAdapter<String> ad = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, MockLocationService.SPEED_LABELS);
        ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        sp.setAdapter(ad);
        sp.setSelection(Prefs.speedIdx(this));
        sp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                Prefs.setSpeedIdx(MainActivity.this, pos);
                MockLocationService.speedMps = MockLocationService.SPEED_VALUES[pos];
            }
            @Override public void onNothingSelected(AdapterView<?> p) { }
        });

        setTarget(last, Prefs.name(this));

        if (!Prefs.guideShown(this) && !SetupChecks.allRequiredOk(this))
            startActivity(new Intent(this, SetupGuideActivity.class));
        else UpdateActivity.autoCheck(this);
    }

    @Override protected void onResume() {
        super.onResume();
        map.onResume();
        IntentFilter f = new IntentFilter(MockLocationService.BROADCAST);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(stateRx, f, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(stateRx, f);
        followMock = true;
        btnSetupWarn.setVisibility(SetupChecks.allRequiredOk(this) ? View.GONE : View.VISIBLE);
        refreshState();
    }

    @Override protected void onPause() {
        super.onPause();
        map.onPause();
        try { unregisterReceiver(stateRx); } catch (Exception ignored) { }
    }

    private void setTarget(GeoPoint p, String name) {
        target = p;
        targetName = name == null ? "" : name;
        targetMarker.setPosition(p);
        if (!map.getOverlays().contains(targetMarker)) map.getOverlays().add(targetMarker);
        tvTarget.setText(String.format(Locale.US, "선택: %s%.6f, %.6f", targetName.isEmpty() ? "" : targetName + "  ", p.getLatitude(), p.getLongitude()));
        map.invalidate();
    }

    private void applyTyped() {
        double[] ll = CoordParser.parsePair(etCoord.getText().toString());
        if (ll == null) { Toast.makeText(this, "좌표 형식을 확인하세요 (예: 38.1234, 128.5678)", Toast.LENGTH_LONG).show(); return; }
        GeoPoint p = new GeoPoint(ll[0], ll[1]);
        setTarget(p, "");
        map.getController().animateTo(p);
    }

    private void startAtTarget() {
        if (target == null) target = (GeoPoint) map.getMapCenter();
        if (ensureReady(this)) {
            MockLocationService.start(this, target.getLatitude(), target.getLongitude(), targetName);
            followMock = true;
            Toast.makeText(this, "위치 고정 시작", Toast.LENGTH_SHORT).show();
        }
    }

    /** 위치 고정 전 필수 설정 확인. 안 되어 있으면 가이드로 안내 */
    public static boolean ensureReady(Activity a) {
        if (!SetupChecks.granted(a, Manifest.permission.ACCESS_FINE_LOCATION)) {
            SetupChecks.open(a, "loc_perm");
            return false;
        }
        if (!SetupChecks.isMockApp(a)) {
            new AlertDialog.Builder(a)
                    .setTitle("모의 위치 앱 설정 필요")
                    .setMessage("개발자 옵션 → '모의 위치 앱 선택'에서 이 앱을 선택해야 위치를 고정할 수 있습니다.\n설정 가이드로 이동할까요?")
                    .setPositiveButton("설정 가이드", (d, w) -> a.startActivity(new Intent(a, SetupGuideActivity.class)))
                    .setNegativeButton("취소", null).show();
            return false;
        }
        return true;
    }

    private void refreshState() {
        if (MockLocationService.lastError != null) {
            String err = MockLocationService.lastError;
            MockLocationService.lastError = null;
            new AlertDialog.Builder(this).setTitle("위치 고정 실패").setMessage(err)
                    .setPositiveButton("설정 가이드", (d, w) -> startActivity(new Intent(this, SetupGuideActivity.class)))
                    .setNegativeButton("닫기", null).show();
        }
        if (MockLocationService.running) {
            GeoPoint p = new GeoPoint(MockLocationService.lat, MockLocationService.lon);
            String n = MockLocationService.name;
            tvStatus.setText(String.format(Locale.US, "● 고정 중%s\n%.6f, %.6f",
                    n == null || n.isEmpty() ? "" : " : " + n, p.getLatitude(), p.getLongitude()));
            tvStatus.setBackgroundColor(0xCC2E7D32);
            mockMarker.setPosition(p);
            if (!map.getOverlays().contains(mockMarker)) map.getOverlays().add(mockMarker);
            if (followMock) map.getController().setCenter(p);
        } else {
            tvStatus.setText("● 중지됨");
            tvStatus.setBackgroundColor(0xCC000000);
            map.getOverlays().remove(mockMarker);
        }
        map.invalidate();
    }

    private void saveFavorite() {
        if (target == null) return;
        EditText et = new EditText(this);
        et.setHint("이름");
        et.setText(targetName);
        new AlertDialog.Builder(this).setTitle("즐겨찾기에 저장").setView(et)
                .setPositiveButton("저장", (d, w) -> {
                    String n = et.getText().toString().trim();
                    PointStore.add(this, new Point(n.isEmpty() ? "즐겨찾기" : n, target.getLatitude(), target.getLongitude(), PointStore.FAV));
                    Toast.makeText(this, "저장됨", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("취소", null).show();
    }

    private void toggleJoystick() {
        if (Build.VERSION.SDK_INT >= 23 && !android.provider.Settings.canDrawOverlays(this)) {
            new AlertDialog.Builder(this).setTitle("권한 필요")
                    .setMessage("조이스틱을 다른 앱 위에 띄우려면 '다른 앱 위에 표시' 권한이 필요합니다.")
                    .setPositiveButton("설정 열기", (d, w) -> SetupChecks.open(this, "overlay"))
                    .setNegativeButton("취소", null).show();
            return;
        }
        if (!MockLocationService.running) {
            Toast.makeText(this, "먼저 위치 고정을 시작하세요", Toast.LENGTH_SHORT).show();
            return;
        }
        Intent i = new Intent(this, JoystickService.class);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (MockLocationService.running) {
            followMock = true;
            setTarget(new GeoPoint(MockLocationService.lat, MockLocationService.lon), MockLocationService.name);
        }
    }
}
