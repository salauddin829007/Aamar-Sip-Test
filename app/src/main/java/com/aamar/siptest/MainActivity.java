package com.aamar.siptest;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.*;

import org.linphone.core.*;

public class MainActivity extends Activity {
    private EditText proxy, domain, port, username, authId, password, target;
    private TextView status, log;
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
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(28, 24, 28, 24);
        scroll.addView(root);
        setContentView(scroll);

        TextView title = new TextView(this); title.setText("Aamar SIP Test"); title.setTextSize(25); title.setPadding(0,0,0,12); root.addView(title);
        status = new TextView(this); status.setText("Not connected"); status.setTextSize(16); root.addView(status);
        proxy = field(root, "Outbound Proxy IP", "103.101.197.95");
        domain = field(root, "SIP Domain / Registrar (confirm with provider)", "103.101.197.95");
        port = field(root, "SIP Port (5060 is only a test default)", "5060");
        username = field(root, "SIP Username / Extension", "");
        authId = field(root, "Authentication ID (optional)", "");
        password = field(root, "SIP Password", ""); password.setInputType(129);
        target = field(root, "Call destination number / extension", "");

        Button connect = button(root, "Connect / Register"); connect.setOnClickListener(v -> register());
        Button call = button(root, "Call"); call.setOnClickListener(v -> placeCall());
        Button hang = button(root, "Hang up"); hang.setOnClickListener(v -> { if (core != null) core.terminateAllCalls(); });
        Button mute = button(root, "Mute / Unmute"); mute.setOnClickListener(v -> { if (core != null) core.setMicEnabled(!core.isMicEnabled()); });
        Button audio = button(root, "Speaker / Earpiece"); audio.setOnClickListener(v -> toggleAudio());
        log = new TextView(this); log.setText("Ready.\n"); log.setTextSize(12); root.addView(log);
        TextView note = new TextView(this);
        note.setText("\nKeep this app open for the first incoming-call test. Background calling is not included yet. Never share your SIP password.");
        root.addView(note);
    }

    private EditText field(LinearLayout root, String label, String value) {
        TextView t = new TextView(this); t.setText(label); t.setPadding(0, 14, 0, 3); root.addView(t);
        EditText e = new EditText(this); e.setSingleLine(true); e.setText(value);
        root.addView(e, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return e;
    }
    private Button button(LinearLayout root, String text) {
        Button b = new Button(this); b.setText(text); root.addView(b); return b;
    }
    private void say(String s) { runOnUiThread(() -> { status.setText(s); log.append(s + "\n"); }); }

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
