package com.aamar.siptest;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.provider.ContactsContract;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.*;

import org.linphone.core.*;

public class MainActivity extends Activity {
    private EditText username, password, server, target;
    private TextView status, log;
    private Core core;
    private Call activeCall;
    private boolean callRecording = false;
    private String pendingRecordingPath = null;
    private Button recordButton;
    private LinearLayout dialCard, contactCard, contactList;
    private Button dialTab, contactTab;
    private ProxyConfig proxyConfig;
    private volatile boolean registered = false;
    private boolean speakerEnabled = false;
    private String sipDomain = "";
    private String sipUsername = "";

    private final int navy = Color.rgb(13, 27, 82);
    private final int blue = Color.rgb(0, 105, 245);
    private final int purple = Color.rgb(117, 35, 245);
    private final int page = Color.rgb(239, 243, 255);

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(blue);
        getWindow().setNavigationBarColor(Color.rgb(12, 35, 130));
        buildLoginUi();
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 10);
        }
    }

    private GradientDrawable rounded(int color, int stroke, int radius) {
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

    private TextView label(String value, int size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private void buildLoginUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(page);
        LinearLayout root = column();
        root.setPadding(18, 22, 18, 24);
        scroll.addView(root);
        setContentView(scroll);

        LinearLayout hero = column();
        hero.setGravity(Gravity.CENTER);
        hero.setPadding(16, 22, 16, 24);
        hero.setBackground(gradient(blue, purple, 28));
        root.addView(hero);
        hero.addView(label("☎", 42, Color.WHITE, true));
        hero.addView(label("Aamar IP", 32, Color.WHITE, true));
        hero.addView(label("Connect  •  Call  •  Talk", 15, Color.WHITE, false));

        LinearLayout card = column();
        card.setPadding(20, 22, 20, 22);
        card.setBackground(rounded(Color.WHITE, Color.rgb(220, 226, 250), 24));
        card.setElevation(7);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2);
        cp.topMargin = 18;
        root.addView(card, cp);

        TextView heading = label("Sign in to Aamar Calling", 22, navy, true);
        heading.setGravity(Gravity.CENTER);
        card.addView(heading);
        TextView sub = label("Enter the SIP account provided to you", 14, Color.DKGRAY, false);
        sub.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, -2);
        sp.topMargin = 5;
        card.addView(sub, sp);

        username = loginField(card, "SIP Username", "Enter SIP username", false);
        password = loginField(card, "SIP Password", "Enter SIP password", true);
        server = loginField(card, "SIP Server / Domain", "Enter SIP server", false);
        server.setText("");

        CheckBox remember = new CheckBox(this);
        remember.setText("Remember username on this phone");
        remember.setTextColor(navy);
        card.addView(remember);
        String saved = getSharedPreferences("sip_login", MODE_PRIVATE).getString("username", "");
        username.setText(saved);
        remember.setChecked(!saved.isEmpty());

        Button login = primaryButton("Connect Account");
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, 56);
        bp.topMargin = 14;
        card.addView(login, bp);

        status = label("●  Ready to connect", 15, Color.rgb(17, 105, 42), true);
        status.setGravity(Gravity.CENTER);
        status.setPadding(10, 14, 10, 14);
        status.setBackground(rounded(Color.rgb(224, 248, 228), Color.rgb(151, 224, 160), 16));
        LinearLayout.LayoutParams stp = new LinearLayout.LayoutParams(-1, -2);
        stp.topMargin = 14;
        card.addView(status, stp);

        log = label("", 12, Color.DKGRAY, false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = 12;
        card.addView(log, lp);

        TextView footer = label("Aamar SIP  •  Secure internet calling", 12, Color.GRAY, false);
        footer.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(-1, -2);
        fp.topMargin = 18;
        root.addView(footer, fp);

        login.setOnClickListener(v -> {
            String host = server.getText().toString().trim();
            String user = username.getText().toString().trim();
            String pass = password.getText().toString();
            if (host.isEmpty() || user.isEmpty() || pass.isEmpty()) {
                showStatus("Please enter username, password and SIP server.", false);
                return;
            }
            if (remember.isChecked()) {
                getSharedPreferences("sip_login", MODE_PRIVATE).edit().putString("username", user).apply();
            } else {
                getSharedPreferences("sip_login", MODE_PRIVATE).edit().remove("username").apply();
            }
            sipDomain = host;
            sipUsername = user;
            connect(user, pass, host);
        });
    }

    private EditText loginField(LinearLayout parent, String title, String hint, boolean secret) {
        TextView t = label(title, 14, navy, true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-1, -2);
        tlp.topMargin = 13;
        parent.addView(t, tlp);
        EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setTextSize(16);
        e.setHint(hint);
        e.setPadding(15, 8, 15, 8);
        e.setBackground(rounded(Color.rgb(245, 247, 255), Color.rgb(203, 213, 239), 14));
        if (secret) e.setInputType(129);
        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(-1, 52);
        ep.topMargin = 5;
        parent.addView(e, ep);
        return e;
    }

    private Button primaryButton(String title) {
        Button b = new Button(this);
        b.setText(title);
        b.setTextColor(Color.WHITE);
        b.setTextSize(16);
        b.setAllCaps(false);
        b.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        b.setBackground(gradient(blue, purple, 22));
        return b;
    }

    private Button actionButton(String title) {
        Button b = new Button(this);
        b.setText(title);
        b.setTextSize(15);
        b.setAllCaps(false);
        b.setTextColor(navy);
        b.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        b.setBackground(rounded(Color.WHITE, Color.rgb(215, 222, 245), 16));
        return b;
    }

    private void showStatus(String message, boolean success) {
        runOnUiThread(() -> {
            if (status != null) {
                status.setText((success ? "●  " : "•  ") + message);
                status.setTextColor(success ? Color.rgb(17, 105, 42) : Color.rgb(155, 45, 35));
            }
            if (log != null) log.append(message + "\n");
        });
    }

    private void connect(String user, String pass, String host) {
        try {
            registered = false;
            showStatus("Connecting to SIP server...", true);
            if (core != null) {
                try { core.stop(); } catch (Exception ignored) {}
                core = null;
            }

            Factory factory = Factory.instance();
            core = factory.createCore(null, null, this);
            core.addListener(new CoreListenerStub() {
                @Override public void onRegistrationStateChanged(Core c, ProxyConfig cfg,
                        RegistrationState state, String message) {
                    registered = state == RegistrationState.Ok;
                    if (registered) {
                        runOnUiThread(() -> {
                            showStatus("SIP account connected successfully.", true);
                            buildCallDashboard();
                        });
                    } else {
                        showStatus("SIP " + state + ": " + message, false);
                    }
                }

                @Override public void onCallStateChanged(Core c, Call call, Call.State state, String message) {
                    if (state == Call.State.StreamsRunning) {
                        activeCall = call;
                        showStatus("Call connected. Mute, speaker and recording are available.", true);
                    } else if (state == Call.State.End || state == Call.State.Error || state == Call.State.Released) {
                        if (callRecording) { try { call.stopRecording(); } catch (Exception ignored) {} }
                        callRecording = false;
                        activeCall = null;
                        runOnUiThread(() -> { if (recordButton != null) recordButton.setText("Start Recording"); });
                        showStatus("Call " + state + ": " + message, false);
                    } else {
                        showStatus("Call " + state + ": " + message, false);
                    }
                }
            });

            AuthInfo auth = factory.createAuthInfo(user, user, pass, null, null, host);
            core.addAuthInfo(auth);
            Address identity = core.interpretUrl("sip:" + user + "@" + host);
            if (identity == null) {
                showStatus("Invalid SIP server or account address.", false);
                return;
            }
            proxyConfig = core.createProxyConfig();
            proxyConfig.setIdentityAddress(identity);
            proxyConfig.setServerAddr("sip:" + host + ":5060;transport=udp");
            proxyConfig.setRoute("sip:" + host + ":5060;transport=udp");
            proxyConfig.setRegisterEnabled(true);
            core.addProxyConfig(proxyConfig);
            core.setDefaultProxyConfig(proxyConfig);
            core.start();
            showStatus("Registration request sent. Waiting for server...", true);
        } catch (Exception e) {
            showStatus("Connection error: " + e.getMessage(), false);
        }
    }

    private void buildCallDashboard() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(page);
        LinearLayout root = column();
        root.setPadding(18, 22, 18, 24);
        scroll.addView(root);
        setContentView(scroll);

        LinearLayout hero = column();
        hero.setGravity(Gravity.CENTER);
        hero.setPadding(16, 24, 16, 24);
        hero.setBackground(gradient(blue, purple, 26));
        root.addView(hero);
        hero.addView(label("☎", 40, Color.WHITE, true));
        hero.addView(label("Aamar IP", 29, Color.WHITE, true));
        hero.addView(label("Your SIP account is connected", 14, Color.WHITE, false));

        LinearLayout account = column();
        account.setPadding(18, 18, 18, 18);
        account.setBackground(rounded(Color.WHITE, Color.rgb(220, 226, 250), 20));
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(-1, -2);
        ap.topMargin = 16;
        root.addView(account, ap);

        LinearLayout mainTabs = new LinearLayout(this);
        mainTabs.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams mtp = new LinearLayout.LayoutParams(-1, -2);
        mtp.topMargin = 14;
        root.addView(mainTabs, mtp);
        dialTab = actionButton("Dial");
        contactTab = actionButton("Contact");
        mainTabs.addView(dialTab, new LinearLayout.LayoutParams(0, 48, 1));
        LinearLayout.LayoutParams ctp = new LinearLayout.LayoutParams(0, 48, 1);
        ctp.leftMargin = 8;
        mainTabs.addView(contactTab, ctp);
        dialTab.setOnClickListener(v -> showMainTab(true));
        contactTab.setOnClickListener(v -> showMainTab(false));
        account.addView(label("CONNECTED ACCOUNT", 12, Color.GRAY, true));
        TextView userLine = label(sipUsername, 21, navy, true);
        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(-1, -2);
        ulp.topMargin = 4;
        account.addView(userLine, ulp);
        account.addView(label(sipDomain + "  •  SIP over UDP", 13, Color.DKGRAY, false));

        dialCard = column();
        dialCard.setPadding(18, 20, 18, 18);
        dialCard.setBackground(rounded(Color.WHITE, Color.rgb(220, 226, 250), 20));
        LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(-1, -2);
        dp.topMargin = 16;
        root.addView(dialCard, dp);
        dialCard.addView(label("Call a phone number or extension", 18, navy, true));
        target = new EditText(this);
        target.setSingleLine(true);
        target.setTextSize(20);
        target.setHint("Enter number");
        target.setInputType(3);
        target.setPadding(15, 10, 15, 10);
        target.setBackground(rounded(Color.rgb(245, 247, 255), Color.rgb(203, 213, 239), 14));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-1, 58);
        tp.topMargin = 14;
        dialCard.addView(target, tp);

        LinearLayout dialModes = new LinearLayout(this);
        dialModes.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams dmp = new LinearLayout.LayoutParams(-1, -2);
        dmp.topMargin = 10;
        dialCard.addView(dialModes, dmp);
        Button recentMode = actionButton("Recent");
        Button keypadMode = actionButton("Keypad");
        dialModes.addView(recentMode, new LinearLayout.LayoutParams(0, 44, 1));
        LinearLayout.LayoutParams kmp = new LinearLayout.LayoutParams(0, 44, 1);
        kmp.leftMargin = 7;
        dialModes.addView(keypadMode, kmp);

        LinearLayout recentPanel = column();
        recentPanel.setPadding(10, 8, 10, 8);
        dialCard.addView(recentPanel);
        LinearLayout keypadPanel = column();
        keypadPanel.setVisibility(View.GONE);
        dialCard.addView(keypadPanel);
        String[][] keys = {{"1","2","3"},{"4","5","6"},{"7","8","9"},{"*","0","#"}};
        for (String[] keyRow : keys) {
            LinearLayout rowKeys = new LinearLayout(this);
            rowKeys.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rkp = new LinearLayout.LayoutParams(-1, -2);
            rkp.topMargin = 5;
            keypadPanel.addView(rowKeys, rkp);
            for (String key : keyRow) {
                Button kb = actionButton(key);
                rowKeys.addView(kb, new LinearLayout.LayoutParams(0, 48, 1));
                kb.setOnClickListener(v -> target.append(key));
            }
        }
        recentMode.setOnClickListener(v -> {
            recentPanel.setVisibility(View.VISIBLE);
            keypadPanel.setVisibility(View.GONE);
            recentPanel.removeAllViews();
            recentPanel.addView(label("Recent calls", 15, navy, true));
            CallLog[] logs = core != null ? core.getCallLogs() : new CallLog[0];
            if (logs == null || logs.length == 0) {
                recentPanel.addView(label("No recent calls yet.", 13, Color.GRAY, false));
            } else {
                for (CallLog item : logs) {
                    TextView entry = label(item.toStr(), 13, navy, false);
                    entry.setPadding(4, 10, 4, 10);
                    recentPanel.addView(entry);
                }
            }
        });
        keypadMode.setOnClickListener(v -> {
            recentPanel.setVisibility(View.GONE);
            keypadPanel.setVisibility(View.VISIBLE);
        });

        Button call = primaryButton("☎   CALL");
        LinearLayout.LayoutParams cbp = new LinearLayout.LayoutParams(-1, 54);
        cbp.topMargin = 14;
        dialCard.addView(call, cbp);
        call.setOnClickListener(v -> placeCall());

        Button hang = actionButton("End Call");
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-1, 50);
        hp.topMargin = 9;
        dialCard.addView(hang, hp);
        hang.setOnClickListener(v -> { if (core != null) core.terminateAllCalls(); });

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
        rp.topMargin = 9;
        dialCard.addView(row, rp);
        Button mute = actionButton("Mute");
        Button audio = actionButton("Loudspeaker");
        recordButton = actionButton("Start Recording");
        row.addView(mute, new LinearLayout.LayoutParams(0, 50, 1));
        LinearLayout.LayoutParams audp = new LinearLayout.LayoutParams(0, 50, 1);
        audp.leftMargin = 6;
        row.addView(audio, audp);
        LinearLayout.LayoutParams recp = new LinearLayout.LayoutParams(0, 50, 1);
        recp.leftMargin = 6;
        row.addView(recordButton, recp);
        mute.setOnClickListener(v -> {
            if (core != null) {
                core.setMicEnabled(!core.isMicEnabled());
                boolean muted = !core.isMicEnabled();
                mute.setText(muted ? "Unmute" : "Mute");
                showStatus(muted ? "Microphone muted." : "Microphone on.", true);
            }
        });
        audio.setOnClickListener(v -> {
            toggleAudio();
            audio.setText(speakerEnabled ? "Earpiece" : "Loudspeaker");
        });
        recordButton.setOnClickListener(v -> toggleRecording());

        contactCard = column();
        contactCard.setPadding(18, 20, 18, 18);
        contactCard.setBackground(rounded(Color.WHITE, Color.rgb(220, 226, 250), 20));
        contactCard.setVisibility(View.GONE);
        LinearLayout.LayoutParams ccp = new LinearLayout.LayoutParams(-1, -2);
        ccp.topMargin = 16;
        root.addView(contactCard, ccp);
        contactCard.addView(label("Phone contacts", 18, navy, true));
        Button importContacts = primaryButton("Import from phone");
        LinearLayout.LayoutParams icp = new LinearLayout.LayoutParams(-1, 50);
        icp.topMargin = 12;
        contactCard.addView(importContacts, icp);
        contactList = column();
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
        clp.topMargin = 10;
        contactCard.addView(contactList, clp);
        importContacts.setOnClickListener(v -> {
            if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.READ_CONTACTS}, 20);
            } else {
                loadPhoneContacts();
            }
        });
        contactList.addView(label("Tap Import from phone to load saved contacts.", 13, Color.GRAY, false));

        status = label("●  Connected and ready", 14, Color.rgb(17, 105, 42), true);
        status.setGravity(Gravity.CENTER);
        status.setPadding(12, 14, 12, 14);
        status.setBackground(rounded(Color.rgb(224, 248, 228), Color.rgb(151, 224, 160), 16));
        LinearLayout.LayoutParams stp = new LinearLayout.LayoutParams(-1, -2);
        stp.topMargin = 14;
        root.addView(status, stp);
        log = label("", 12, Color.DKGRAY, false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = 10;
        root.addView(log, lp);

        Button disconnect = actionButton("Disconnect / Log out");
        LinearLayout.LayoutParams xp = new LinearLayout.LayoutParams(-1, 48);
        xp.topMargin = 16;
        root.addView(disconnect, xp);
        disconnect.setOnClickListener(v -> {
            registered = false;
            try { if (core != null) { core.stop(); core = null; } } catch (Exception ignored) {}
            buildLoginUi();
            showStatus("Disconnected. Sign in to connect again.", false);
        });
    }

    private void showMainTab(boolean showDial) {
        if (dialCard != null) dialCard.setVisibility(showDial ? View.VISIBLE : View.GONE);
        if (contactCard != null) contactCard.setVisibility(showDial ? View.GONE : View.VISIBLE);
        if (dialTab != null) dialTab.setText(showDial ? "● Dial" : "Dial");
        if (contactTab != null) contactTab.setText(showDial ? "Contact" : "● Contact");
        if (!showDial && checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
            loadPhoneContacts();
        }
    }

    private void loadPhoneContacts() {
        if (contactList == null) return;
        contactList.removeAllViews();
        Cursor cursor = null;
        try {
            cursor = getContentResolver().query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER},
                null, null, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC");
            if (cursor == null || cursor.getCount() == 0) {
                contactList.addView(label("No phone contacts found.", 13, Color.GRAY, false));
                return;
            }
            while (cursor.moveToNext()) {
                String name = cursor.getString(0);
                String number = cursor.getString(1);
                LinearLayout item = new LinearLayout(this);
                item.setGravity(Gravity.CENTER_VERTICAL);
                item.setPadding(0, 9, 0, 9);
                item.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout info = column();
                info.addView(label(name == null ? "Unknown contact" : name, 14, navy, true));
                info.addView(label(number == null ? "" : number, 12, Color.GRAY, false));
                item.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
                Button use = actionButton("Dial");
                item.addView(use, new LinearLayout.LayoutParams(-2, 42));
                use.setOnClickListener(v -> {
                    target.setText(number == null ? "" : number);
                    showMainTab(true);
                });
                contactList.addView(item);
                View line = new View(this);
                line.setBackgroundColor(Color.rgb(232, 235, 245));
                contactList.addView(line, new LinearLayout.LayoutParams(-1, 1));
            }
        } catch (Exception e) {
            contactList.addView(label("Could not read contacts: " + e.getMessage(), 12, Color.RED, false));
        } finally {
            if (cursor != null) cursor.close();
        }
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 20 && grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            loadPhoneContacts();
        }
    }

    private void placeCall() {
        try {
            if (core == null || !registered) {
                showStatus("Connect your SIP account before calling.", false);
                return;
            }
            String number = target.getText().toString().trim();
            if (number.isEmpty()) {
                showStatus("Enter the destination phone number.", false);
                return;
            }
            Address destination = core.interpretUrl("sip:" + number + "@" + sipDomain);
            if (destination == null) {
                showStatus("Invalid destination number.", false);
                return;
            }
            CallParams params = core.createCallParams(null);
            if (params == null) {
                showStatus("Could not prepare call settings.", false);
                return;
            }
            java.io.File recDir = new java.io.File(getExternalFilesDir(android.os.Environment.DIRECTORY_MUSIC), "AamarIP");
            if (!recDir.exists() && !recDir.mkdirs()) {
                showStatus("Could not prepare the recording folder.", false);
                return;
            }
            String recStamp = new java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(new java.util.Date());
            pendingRecordingPath = new java.io.File(recDir, "AamarIP_" + recStamp + ".wav").getAbsolutePath();
            params.setRecordFile(pendingRecordingPath);
            core.inviteAddressWithParams(destination, params);
            showStatus("Calling " + number + "...", true);
        } catch (Exception e) {
            showStatus("Call error: " + e.getMessage(), false);
        }
    }

    private void toggleRecording() {
        Call call = activeCall;
        if (call == null || call.getState() != Call.State.StreamsRunning) {
            showStatus("Recording is available only after the call connects.", false);
            return;
        }
        if (!callRecording) {
            new android.app.AlertDialog.Builder(this)
                .setTitle("Start call recording?")
                .setMessage("Ensure recording is permitted by local law and inform the other participant. Obtain consent where required.")
                .setNegativeButton("Cancel", (d, w) -> d.dismiss())
                .setPositiveButton("Start", (d, w) -> {
                    try {
                        if (pendingRecordingPath == null) {
                            showStatus("Recording path is unavailable. Start a new call and try again.", false);
                            return;
                        }
                        call.startRecording();
                        callRecording = true;
                        recordButton.setText("Stop Recording");
                        showStatus("Recording started. Saved in app Music/AamarIP folder.", true);
                    } catch (Exception e) {
                        showStatus("Recording could not start: " + e.getMessage(), false);
                    }
                }).show();
        } else {
            call.stopRecording();
            callRecording = false;
            if (recordButton != null) recordButton.setText("Start Recording");
            showStatus("Recording stopped. File is saved in app Music/AamarIP folder.", true);
        }
    }

    private void toggleAudio() {
        if (core == null) return;
        try {
            speakerEnabled = !speakerEnabled;
            AudioDevice.Type wanted = speakerEnabled ? AudioDevice.Type.Speaker : AudioDevice.Type.Earpiece;
            for (AudioDevice device : core.getAudioDevices()) {
                if (device.getType() == wanted) {
                    core.setOutputAudioDevice(device);
                    showStatus(speakerEnabled ? "Audio routed to speaker." : "Audio routed to earpiece.", true);
                    return;
                }
            }
            speakerEnabled = !speakerEnabled;
            showStatus("Requested audio device is not available.", false);
        } catch (Exception e) {
            showStatus("Audio switch error: " + e.getMessage(), false);
        }
    }

    @Override public void onBackPressed() {
        if (registered) {
            new android.app.AlertDialog.Builder(this)
                .setTitle("Stay connected?")
                .setMessage("Going back may disconnect this SIP test session.")
                .setNegativeButton("Stay", (d, w) -> d.dismiss())
                .setPositiveButton("Disconnect", (d, w) -> {
                    registered = false;
                    try { if (core != null) { core.stop(); core = null; } } catch (Exception ignored) {}
                    buildLoginUi();
                }).show();
        } else {
            super.onBackPressed();
        }
    }

    @Override protected void onDestroy() {
        try { if (core != null) { core.stop(); core = null; } } catch (Exception ignored) {}
        super.onDestroy();
    }
}
