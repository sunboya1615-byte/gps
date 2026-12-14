package com.pinpoint.gps;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.ColorStateList;
import android.os.Build;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import org.osmdroid.config.Configuration;
import org.osmdroid.events.MapEventsReceiver;
import org.osmdroid.tileprovider.tilesource.TileSourceFactory;
import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.CustomZoomButtonsController;
import org.osmdroid.views.MapView;
import org.osmdroid.views.overlay.CopyrightOverlay;
import org.osmdroid.views.overlay.MapEventsOverlay;
import org.osmdroid.views.overlay.Marker;

import java.util.Locale;

public class MainActivity extends Activity {
    public static final String EXTRA_PICK_LAT = "pick_lat", EXTRA_PICK_LON = "pick_lon", EXTRA_PICK_NAME = "pick_name";
    private MapView map;
    private Marker mockMarker, targetMarker;
    private TextView tvStatus, tvStatusSub, tvTarget, tvTargetName, btnStart, btnStop, btnSpeed, btnSetupWarn, btnJoy, btnCenter;
    private View dot;
    private EditText etCoord;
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
        tvStatusSub = findViewById(R.id.tvStatusSub);
        tvTarget = findViewById(R.id.tvTarget);
        tvTargetName = findViewById(R.id.tvTargetName);
        etCoord = findViewById(R.id.etCoord);
        btnStart = findViewById(R.id.btnStart);
        btnStop = findViewById(R.id.btnStop);
        btnSpeed = findViewById(R.id.btnSpeed);
        btnSetupWarn = findViewById(R.id.btnSetupWarn);
        dot = findViewById(R.id.dot);
        btnJoy = findViewById(R.id.btnJoy);
        btnCenter = findViewById(R.id.btnCenter);

        map.setTileSource(TileSourceFactory.MAPNIK);
        map.setMultiTouchControls(true);
        map.getZoomController().setVisibility(CustomZoomButtonsController.Visibility.NEVER);
        map.getController().setZoom(16.0);
        GeoPoint last = new GeoPoint(Prefs.lat(this), Prefs.lon(this));
        map.getController().setCenter(last);
        CopyrightOverlay cr = new CopyrightOverlay(this);
        cr.setOffset(8, (int) (30 * getResources().getDisplayMetrics().density));
        map.getOverlays().add(cr);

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
        btnStart.setOnClickListener(v -> startAtTarget());
        btnStop.setOnClickListener(v -> MockLocationService.stop(this));
        findViewById(R.id.btnList).setOnClickListener(v -> startActivity(new Intent(this, PointListActivity.class)));
        findViewById(R.id.btnFav).setOnClickListener(v -> saveFavorite());
        btnJoy.setOnClickListener(v -> toggleJoystick());
        btnCenter.setOnClickListener(v -> {
            followMock = true;
            GeoPoint p = MockLocationService.running ? new GeoPoint(MockLocationService.lat, MockLocationService.lon) : target;
            if (p != null) map.getController().animateTo(p);
        });
        findViewById(R.id.btnGuide).setOnClickListener(v -> startActivity(new Intent(this, SetupGuideActivity.class)));
        btnSetupWarn.setOnClickListener(v -> startActivity(new Intent(this, SetupGuideActivity.class)));
        findViewById(R.id.btnUpdate).setOnClickListener(v -> startActivity(new Intent(this, UpdateActivity.class)));
        btnSpeed.setOnClickListener(v -> chooseSpeed());
        updateSpeedLabel();

        setTarget(last, Prefs.name(this));
        handlePick(getIntent());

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
        tvTargetName.setText(targetName.isEmpty() ? "선택한 위치" : targetName);
        tvTarget.setText(String.format(Locale.US, "%.6f, %.6f", p.getLatitude(), p.getLongitude()));
        updateStartButton();
        map.invalidate();
    }

    private void applyTyped() {
        double[] ll = CoordParser.parsePair(etCoord.getText().toString());
        if (ll == null) { Toast.makeText(this, "좌표 형식을 확인하세요 (예: 38.1234, 128.5678)", Toast.LENGTH_LONG).show(); return; }
        GeoPoint p = new GeoPoint(ll[0], ll[1]);
        setTarget(p, "");
        followMock = false;
        map.getController().animateTo(p);
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(etCoord.getWindowToken(), 0);
        etCoord.clearFocus();
    }

    private void startAtTarget() {
        if (target == null) target = (GeoPoint) map.getMapCenter();
        if (ensureReady(this)) {
            MockLocationService.start(this, target.getLatitude(), target.getLongitude(), targetName);
            followMock = true;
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
            tvStatus.setText(n == null || n.isEmpty() ? "GPS 고정 중" : "고정 중 · " + n);
            tvStatusSub.setText(String.format(Locale.US, "%.6f, %.6f", p.getLatitude(), p.getLongitude()));
            dot.setBackgroundTintList(ColorStateList.valueOf(0xFF16A34A));
            mockMarker.setPosition(p);
            if (!map.getOverlays().contains(mockMarker)) map.getOverlays().add(mockMarker);
            if (followMock) map.getController().setCenter(p);
            btnStop.setVisibility(View.VISIBLE);
        } else {
            tvStatus.setText("GPS 고정 꺼짐");
            tvStatusSub.setText("실제 GPS 사용 중");
            dot.setBackgroundTintList(ColorStateList.valueOf(0xFF94A3B8));
            map.getOverlays().remove(mockMarker);
            btnStop.setVisibility(View.GONE);
        }
        btnCenter.setVisibility(MockLocationService.running ? View.VISIBLE : View.GONE);
        btnJoy.setText(JoystickService.showing ? "조이스틱 끄기" : "조이스틱 켜기");
        updateStartButton();
        map.invalidate();
    }

    private void updateStartButton() {
        if (btnStart == null || target == null) return;
        boolean same = MockLocationService.running
                && Math.abs(MockLocationService.lat - target.getLatitude()) < 1e-7
                && Math.abs(MockLocationService.lon - target.getLongitude()) < 1e-7;
        btnStart.setText(!MockLocationService.running ? "이 위치로 고정" : same ? "고정 중" : "여기로 이동");
        btnStart.setAlpha(same ? 0.55f : 1f);
    }

    private void chooseSpeed() {
        new AlertDialog.Builder(this).setTitle("조이스틱 이동 속도")
                .setSingleChoiceItems(MockLocationService.SPEED_LABELS, Prefs.speedIdx(this), (d, w) -> {
                    Prefs.setSpeedIdx(this, w);
                    MockLocationService.speedMps = MockLocationService.SPEED_VALUES[w];
                    updateSpeedLabel();
                    d.dismiss();
                }).show();
    }

    private void updateSpeedLabel() {
        btnSpeed.setText("조이스틱 이동속도: " + MockLocationService.SPEED_LABELS[Math.min(Prefs.speedIdx(this), MockLocationService.SPEED_LABELS.length - 1)] + "  ▾");
    }

    private void saveFavorite() {
        if (target == null) return;
        EditText et = new EditText(this);
        et.setHint("이름");
        et.setText(targetName);
        int p = (int) (20 * getResources().getDisplayMetrics().density);
        android.widget.FrameLayout box = new android.widget.FrameLayout(this);
        box.setPadding(p, p / 2, p, 0);
        box.addView(et);
        new AlertDialog.Builder(this).setTitle("즐겨찾기에 저장").setView(box)
                .setPositiveButton("저장", (d, w) -> {
                    String n = et.getText().toString().trim();
                    PointStore.add(this, new Point(n.isEmpty() ? "즐겨찾기" : n, target.getLatitude(), target.getLongitude(), PointStore.FAV));
                    Toast.makeText(this, "즐겨찾기에 저장했어요", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("취소", null).show();
    }

    private void toggleJoystick() {
        if (!android.provider.Settings.canDrawOverlays(this)) {
            new AlertDialog.Builder(this).setTitle("권한 필요")
                    .setMessage("조이스틱을 다른 앱 위에 띄우려면 '다른 앱 위에 표시' 권한이 필요합니다.")
                    .setPositiveButton("설정 열기", (d, w) -> SetupChecks.open(this, "overlay"))
                    .setNegativeButton("취소", null).show();
            return;
        }
        if (JoystickService.showing) {
            stopService(new Intent(this, JoystickService.class));
            btnJoy.postDelayed(this::refreshState, 200);
            return;
        }
        if (!MockLocationService.running) {
            Toast.makeText(this, "먼저 [이 위치로 고정]을 눌러 고정을 시작하세요.\n조이스틱은 고정된 위치를 움직이는 기능입니다.", Toast.LENGTH_LONG).show();
            return;
        }
        Toast.makeText(this, "조이스틱을 띄웠어요. 다른 앱 위에서도 위치를 움직일 수 있어요", Toast.LENGTH_SHORT).show();
        Intent i = new Intent(this, JoystickService.class);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (!handlePick(intent) && MockLocationService.running) {
            followMock = true;
            setTarget(new GeoPoint(MockLocationService.lat, MockLocationService.lon), MockLocationService.name);
        }
    }

    /** 좌표 목록에서 고른 위치: 지도만 이동하고 선택 상태로 둔다 (고정은 버튼으로) */
    private boolean handlePick(Intent i) {
        if (i == null || !i.hasExtra(EXTRA_PICK_LAT)) return false;
        GeoPoint p = new GeoPoint(i.getDoubleExtra(EXTRA_PICK_LAT, 0), i.getDoubleExtra(EXTRA_PICK_LON, 0));
        String n = i.getStringExtra(EXTRA_PICK_NAME);
        i.removeExtra(EXTRA_PICK_LAT);
        setTarget(p, n);
        followMock = false;
        map.getController().setZoom(17.0);
        map.getController().animateTo(p);
        Toast.makeText(this, "'" + n + "' 선택됨 · [이 위치로 고정]을 누르면 고정됩니다", Toast.LENGTH_LONG).show();
        return true;
    }
}
