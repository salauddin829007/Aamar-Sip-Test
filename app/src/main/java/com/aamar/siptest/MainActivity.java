package com.aamar.siptest;

import android.Manifest;
import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.Gravity;
import android.widget.*;

import org.linphone.core.*;

public class MainActivity extends Activity {
    private EditText proxy, domain, port, username, authId, password, target, server;
    private TextView status, log, callPanel;
    private Core core;
    private ProxyConfig proxyConfig;
    private boolean registered = false;
    private boolean speakerEnabled = false;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        buildUi();
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 10);
    }

    private void buildUi() {
        getWindow().setStatusBarColor(Color.rgb(0, 91, 235));
        getWindow().setNavigationBarColor(Color.rgb(12, 35, 130));
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Color.rgb(238, 242, 255));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(22, 24, 22, 24);
        scroll.addView(root);
        setContentView(scroll);

        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setGravity(Gravity.CENTER);
        hero.setPadding(12, 24, 12, 26);
        hero.setBackground(gradient(Color.rgb(0, 105, 245), Color.rgb(117, 35, 245), 28));
        root.addView(hero);
        TextView logo = text("☎", 46, Color.WHITE, true);
        hero.addView(logo);
        hero.addView(text("Aamar SIP", 34, Color.WHITE, true));
        hero.addView(text("Connect  •  Call  •  Talk", 17, Color.WHITE, false));

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(20, 24, 20, 22);
        card.setBackground(shape(Color.WHITE, Color.rgb(220, 226, 250), 26));
        card.setElevation(8);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2);
        cp.topMargin = 18;
        root.addView(card, cp);

        TextView heading = text("Login to Your SIP Account", 23, Color.rgb(8, 29, 112), true);
        heading.setGravity(Gravity.CENTER);
        card.addView(heading);
        TextView sub = text("Enter your SIP details to continue", 14, Color.rgb(91, 105, 155), false);
        sub.setGravity(Gravity.CENTER);
        card.addView(sub);

        username = loginField(card, "SIP Username", "Enter SIP username", false);
        password = loginField(card, "SIP Password", "Enter SIP password", true);
        server = loginField(card, "SIP Server", "Enter SIP server address", false);
        server.setText("103.101.197.95");

        CheckBox remember = new CheckBox(this);
        remember.setText("Remember username");
        remember.setTextColor(Color.rgb(8, 29, 112));
        card.addView(remember);
        String saved = getSharedPreferences("sip_login", MODE_PRIVATE).getString("username", "");
        username.setText(saved);
        remember.setChecked(!saved.isEmpty());

        Button login = new Button(this);
        login.setText("➜   Login / Register");
        login.setTextColor(Color.WHITE);
        login.setTextSize(18);
        login.setAllCaps(false);
        login.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        login.setBackground(gradient(Color.rgb(0, 111, 245), Color.rgb(153, 20, 242), 24));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, 58);
        bp.topMargin = 14;
        card.addView(login, bp);

        status = text("●  Ready to Connect\n    SIP over UDP", 16, Color.rgb(17, 105, 42), true);
        status.setGravity(Gravity.CENTER);
        status.setPadding(10, 14, 10, 14);
        status.setBackground(shape(Color.rgb(224, 248, 228), Color.rgb(151, 224, 160), 18));
        LinearLayout.LayoutParams stp = new LinearLayout.LayoutParams(-1, -2);
        stp.topMargin = 16;
        card.addView(status, stp);

        TextView features = text("☎  HD Call       ◆  Secure       ⚡  Fast       ◎  Global", 13, Color.rgb(8, 29, 112), true);
        features.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(-1, -2);
        fp.topMargin = 22;
        root.addView(features, fp);

        callPanel = text("CALLING CONTROLS", 18, Color.rgb(8, 29, 112), true);
        callPanel.setPadding(0, 24, 0, 8);
        root.addView(callPanel);
        callPanel.setVisibility(View.GONE);
        target = field(root, "Call destination number / extension", "");
        Button call = button(root, "Call"); call.setOnClickListener(v -> placeCall());
        Button hang = button(root, "Hang up"); hang.setOnClickListener(v -> { if (core != null) core.terminateAllCalls(); });
        Button mute = button(root, "Mute / Unmute"); mute.setOnClickListener(v -> { if (core != null) core.setMicEnabled(!core.isMicEnabled()); });
        Button audio = button(root, "Speaker / Earpiece"); audio.setOnClickListener(v -> toggleAudio());
        target.setVisibility(View.GONE); call.setVisibility(View.GONE); hang.setVisibility(View.GONE);
        mute.setVisibility(View.GONE); audio.setVisibility(View.GONE);
        root.setTag(new View[]{target, call, hang, mute, audio});

        log = text("", 12, Color.DKGRAY, false);
        root.addView(log);
        TextView footer = text("Aamar SIP  •  Secure VoIP", 12, Color.GRAY, false);
        footer.setGravity(Gravity.CENTER);
        root.addView(footer);

        proxy = hiddenField(root, "103.101.197.95");
        domain = hiddenField(root, "103.101.197.95");
        port = hiddenField(root, "5060");
        authId = hiddenField(root, "");

        login.setOnClickListener(v -> {
            String host = server.getText().toString().trim();
            if (host.isEmpty()) { say("Enter SIP server address."); return; }
            if (remember.isChecked()) getSharedPreferences("sip_login", MODE_PRIVATE).edit()
                    .putString("username", username.getText().toString().trim()).apply();
            else getSharedPreferences("sip_login", MODE_PRIVATE).edit().remove("username").apply();
            proxy.setText(host);
            domain.setText(host);
            port.setText("5060");
            register();
        });
    }

    private GradientDrawable shape(int color, int stroke, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radius);
        if (stroke != 0) d.setStroke(2, stroke);
        return d;
    }

    private GradientDrawable gradient(int start, int end, int radius) {
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{start, end});
        d.setCornerRadius(radius);
        return d;
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }

    private EditText loginField(LinearLayout parent, String label, String hint, boolean secret) {
        TextView l = text(label, 15, Color.rgb(0, 75, 210), true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = 10;
        parent.addView(l, lp);
        EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setTextSize(16);
        e.setHint(hint);
        e.setPadding(16, 10, 16, 10);
        e.setBackground(shape(Color.rgb(244, 247, 255), Color.rgb(203, 213, 239), 16));
        if (secret) e.setInputType(129);
        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(-1, 54);
        ep.topMargin = 5;
        parent.addView(e, ep);
        return e;
    }

    private EditText hiddenField(LinearLayout parent, String value) {
        EditText e = new EditText(this);
        e.setText(value);
        e.setVisibility(View.GONE);
        parent.addView(e);
        return e;
    }

    private EditText field(LinearLayout parent, String label, String hint) {
        TextView t = text(label, 14, Color.rgb(8, 29, 112), true);
        parent.addView(t);
        EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setHint(hint);
        parent.addView(e);
        return e;
    }

    private Button button(LinearLayout parent, String label) {
        Button b = new Button(this);
        b.setText(label);
        parent.addView(b);
        return b;
    }

    private void say(String s) {
        runOnUiThread(() -> {
            if (status != null) status.setText("●  " + s + "\n    SIP over UDP");
            if (log != null) log.append(s + "\n");
            if (registered && callPanel != null) {
                callPanel.setVisibility(View.VISIBLE);
                View[] controls = (View[]) ((ViewGroup) callPanel.getParent()).getTag();
                for (View control : controls) control.setVisibility(View.VISIBLE);
            }
        });
    }

    private void register() {
        try {
            String user = username.getText().toString().trim();
            String realm = domain.getText().toString().trim();
            String proxyIp = proxy.getText().toString().trim();
            String pass = password.getText().toString();
            int p = Integer.parseInt(port.getText().toString().trim());
            if (user.isEmpty() || realm.isEmpty() || pass.isEmpty()) { say("Enter username, SIP domain and password."); return; }
            say("Starting SIP core...");
            Factory factory = Factory.instance();
            core = factory.createCore(null, null, this);
            core.addListener(new CoreListenerStub() {
                @Override public void onRegistrationStateChanged(Core c, ProxyConfig cfg, RegistrationState state, String message) {
                    say("Registration: " + state + " " + message);
                    registered = state == RegistrationState.Ok;
                }
                @Override public void onCallStateChanged(Core c, Call call, Call.State state, String message) {
                    say("Call: " + state + " " + message);
                    if (state == Call.State.IncomingReceived) say("Incoming call. Answer from the call notification in the app if available.");
                }
            });
            AuthInfo auth = factory.createAuthInfo(user, authId.getText().toString().trim().isEmpty() ? user : authId.getText().toString().trim(), pass, null, null, realm);
            core.addAuthInfo(auth);
            Address identity = core.interpretUrl("sip:" + user + "@" + realm);
            proxyConfig = core.createProxyConfig();
            proxyConfig.setIdentityAddress(identity);
            proxyConfig.setServerAddr("sip:" + realm + ":" + p + ";transport=udp");
            proxyConfig.setRoute("sip:" + proxyIp + ":" + p + ";transport=udp");
            proxyConfig.setRegisterEnabled(true);
            core.addProxyConfig(proxyConfig);
            core.setDefaultProxyConfig(proxyConfig);
            core.start();
            say("SIP registration requested. Wait for the result.");
        } catch (Exception e) { say("Setup error: " + e.getMessage()); }
    }

    private void placeCall() {
        try {
            if (core == null || !registered) { say("Register successfully before calling."); return; }
            String number = target.getText().toString().trim();
            if (number.isEmpty()) { say("Enter destination number."); return; }
            core.invite("sip:" + number + "@" + domain.getText().toString().trim());
        } catch (Exception e) { say("Call error: " + e.getMessage()); }
    }
    private void toggleAudio() {
        if (core == null) return;
        try {
            speakerEnabled = !speakerEnabled;
            AudioDevice.Type wanted = speakerEnabled ? AudioDevice.Type.Speaker : AudioDevice.Type.Earpiece;
            for (AudioDevice device : core.getAudioDevices()) {
                if (device.getType() == wanted) {
                    core.setOutputAudioDevice(device);
                    say(speakerEnabled ? "Audio routed to speaker." : "Audio routed to earpiece.");
                    return;
                }
            }
            speakerEnabled = !speakerEnabled;
            say("Requested audio device is not available.");
        } catch (Exception e) { say("Audio switch: " + e.getMessage()); }
    }
    @Override protected void onDestroy() {
        try { if (core != null) { core.stop(); core = null; } } catch (Exception ignored) {}
        super.onDestroy();
    }
}
