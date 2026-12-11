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
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.method.HideReturnsTransformationMethod;
import android.text.method.PasswordTransformationMethod;
import android.view.Gravity;
import android.view.View;
import android.widget.*;

import org.linphone.core.*;

public class MainActivity extends Activity {
    private EditText username, password, server, port, target;
    private Button loginButton;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable regTimeout;
    private boolean dashboardShown = false;
    private int sipPort = 0;
    private static final int INFO = 0, OK = 1, ERR = 2;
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
        getWindow().setStatusBarColor(navy);
        getWindow().setNavigationBarColor(Color.rgb(12, 35, 130));
        buildLoginUi();
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 10);
        }
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable rounded(int color, int stroke, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        if (stroke != 0) d.setStroke(dp(1), stroke);
        return d;
    }

    private GradientDrawable heroBackground() {
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{navy, blue, purple});
        float r = dp(28);
        d.setCornerRadii(new float[]{0, 0, 0, 0, r, r, r, r});
        return d;
    }

    private GradientDrawable gradient(int start, int end, int radius) {
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{start, end});
        d.setCornerRadius(dp(radius));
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

    /** Builds a full-screen page with a navy→blue→purple header and returns the body column to fill. */
    private LinearLayout screen(String icon, String title, String subtitle) {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(page);
        LinearLayout outer = column();
        scroll.addView(outer, new FrameLayout.LayoutParams(-1, -2));
        setContentView(scroll);

        LinearLayout hero = column();
        hero.setGravity(Gravity.CENTER);
        hero.setBackground(heroBackground());
        hero.setPadding(dp(16), dp(24), dp(16), dp(26));
        hero.addView(label(icon, 40, Color.WHITE, true));
        hero.addView(label(title, 30, Color.WHITE, true));
        hero.addView(label(subtitle, 14, Color.WHITE, false));
        outer.addView(hero, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout body = column();
        body.setPadding(dp(18), dp(18), dp(18), dp(24));
        outer.addView(body, new LinearLayout.LayoutParams(-1, -2));

        // Android 15 draws apps edge-to-edge: keep the header and content clear of the system bars.
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            hero.setPadding(dp(16), dp(24) + insets.getSystemWindowInsetTop(), dp(16), dp(26));
            outer.setPadding(insets.getSystemWindowInsetLeft(), 0, insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets;
        });
        scroll.requestApplyInsets();
        return body;
    }

    private void buildLoginUi() {
        dashboardShown = false;
        cancelRegTimeout();
        LinearLayout root = screen("☎", "Aamar IP", "Connect  •  Call  •  Talk");

        LinearLayout card = column();
        card.setPadding(dp(20), dp(22), dp(20), dp(22));
        card.setBackground(rounded(Color.WHITE, Color.rgb(220, 226, 250), 24));
        card.setElevation(dp(3));
        root.addView(card, new LinearLayout.LayoutParams(-1, -2));

        TextView heading = label("Sign in to Aamar IP", 22, navy, true);
        heading.setGravity(Gravity.CENTER);
        card.addView(heading, new LinearLayout.LayoutParams(-1, -2));
        TextView sub = label("Enter your own SIP account details", 14, Color.DKGRAY, false);
        sub.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, -2);
        sp.topMargin = dp(5);
        card.addView(sub, sp);

        username = loginField(card, "SIP Username", "Enter SIP username",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        password = loginField(card, "SIP Password", "Enter SIP password",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        CheckBox showPass = new CheckBox(this);
        showPass.setText("Show password");
        showPass.setTextColor(navy);
        card.addView(showPass);
        showPass.setOnCheckedChangeListener((b, checked) -> {
            password.setTransformationMethod(checked
                    ? HideReturnsTransformationMethod.getInstance()
                    : PasswordTransformationMethod.getInstance());
            password.setSelection(password.length());
        });
        server = loginField(card, "SIP Server / Domain", "Enter SIP server",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        port = loginField(card, "SIP Port", "Enter SIP port", InputType.TYPE_CLASS_NUMBER);

        CheckBox remember = new CheckBox(this);
        remember.setText("Remember username, server and port on this phone (password is never saved)");
        remember.setTextColor(navy);
        LinearLayout.LayoutParams rmp = new LinearLayout.LayoutParams(-1, -2);
        rmp.topMargin = dp(8);
        card.addView(remember, rmp);
        android.content.SharedPreferences prefs = getSharedPreferences("sip_login", MODE_PRIVATE);
        String savedUser = prefs.getString("username", "");
        username.setText(savedUser);
        server.setText(prefs.getString("server", ""));
        port.setText(prefs.getString("port", ""));
        remember.setChecked(!savedUser.isEmpty());

        Button login = primaryButton("Connect Account");
        loginButton = login;
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, dp(56));
        bp.topMargin = dp(14);
        card.addView(login, bp);

        status = label("●  Ready to connect", 15, Color.rgb(23, 60, 160), true);
        status.setGravity(Gravity.CENTER);
        status.setPadding(dp(10), dp(14), dp(10), dp(14));
        status.setBackground(rounded(Color.rgb(232, 239, 255), Color.rgb(175, 196, 245), 16));
        LinearLayout.LayoutParams stp = new LinearLayout.LayoutParams(-1, -2);
        stp.topMargin = dp(14);
        card.addView(status, stp);

        log = label("", 12, Color.DKGRAY, false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(12);
        card.addView(log, lp);

        TextView footer = label("Aamar IP  •  Secure internet calling", 12, Color.GRAY, false);
        footer.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(-1, -2);
        fp.topMargin = dp(18);
        root.addView(footer, fp);

        login.setOnClickListener(v -> {
            String user = username.getText().toString().trim();
            String pass = password.getText().toString();
            String host = cleanHost(server.getText().toString());
            String portText = port.getText().toString().trim();
            int colon = host.indexOf(':');
            if (colon > 0 && colon == host.lastIndexOf(':')) {   // user typed host:port in the server box
                if (portText.isEmpty()) portText = host.substring(colon + 1);
                host = host.substring(0, colon);
            }
            if (user.isEmpty() || pass.isEmpty() || host.isEmpty() || portText.isEmpty()) {
                setStatus("Please enter username, password, server and port.", ERR);
                return;
            }
            int portNum = -1;
            try { portNum = Integer.parseInt(portText); } catch (NumberFormatException ignored) {}
            if (portNum < 1 || portNum > 65535) {
                setStatus("Enter a valid SIP port (1 to 65535).", ERR);
                port.requestFocus();
                return;
            }
            android.content.SharedPreferences.Editor ed = getSharedPreferences("sip_login", MODE_PRIVATE).edit();
            if (remember.isChecked()) {
                ed.putString("username", user).putString("server", host).putString("port", String.valueOf(portNum));
            } else {
                ed.remove("username").remove("server").remove("port");
            }
            ed.apply();
            sipDomain = host;
            sipUsername = user;
            sipPort = portNum;
            login.setEnabled(false);
            login.setAlpha(0.6f);
            connect(user, pass, host, portNum);
        });
    }

    /** Accepts "sip:host", "host/path" or "user@host" and returns just the host (and optional :port). */
    private String cleanHost(String raw) {
        String h = raw == null ? "" : raw.trim();
        h = h.replaceFirst("(?i)^sips?:", "").replaceFirst("^//", "");
        int slash = h.indexOf('/');
        if (slash >= 0) h = h.substring(0, slash);
        int at = h.lastIndexOf('@');
        if (at >= 0) h = h.substring(at + 1);
        return h.trim();
    }

    private EditText loginField(LinearLayout parent, String title, String hint, int inputType) {
        TextView t = label(title, 14, navy, true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-1, -2);
        tlp.topMargin = dp(13);
        parent.addView(t, tlp);
        EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setTextSize(16);
        e.setTextColor(navy);
        e.setHintTextColor(Color.rgb(140, 150, 180));
        e.setHint(hint);
        e.setInputType(inputType);
        e.setPadding(dp(15), dp(8), dp(15), dp(8));
        e.setBackground(rounded(Color.rgb(245, 247, 255), Color.rgb(203, 213, 239), 14));
        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(-1, dp(52));
        ep.topMargin = dp(5);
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

    private void setStatus(String message, int kind) {
        runOnUiThread(() -> {
            if (status != null) {
                int fg, bg, stroke;
                String mark;
                if (kind == OK) {
                    fg = Color.rgb(17, 105, 42); bg = Color.rgb(224, 248, 228); stroke = Color.rgb(151, 224, 160); mark = "●  ";
                } else if (kind == ERR) {
                    fg = Color.rgb(155, 45, 35); bg = Color.rgb(253, 232, 230); stroke = Color.rgb(240, 170, 160); mark = "•  ";
                } else {
                    fg = Color.rgb(23, 60, 160); bg = Color.rgb(232, 239, 255); stroke = Color.rgb(175, 196, 245); mark = "●  ";
                }
                status.setText(mark + message);
                status.setTextColor(fg);
                status.setBackground(rounded(bg, stroke, 16));
            }
            if (log != null) {
                log.append(message + "\n");
                CharSequence t = log.getText();
                if (t.length() > 2000) log.setText(t.subSequence(t.length() - 1500, t.length()));
            }
        });
    }

    private void showStatus(String message, boolean success) {
        setStatus(message, success ? OK : ERR);
    }

    private void enableLogin() {
        runOnUiThread(() -> {
            if (loginButton != null) { loginButton.setEnabled(true); loginButton.setAlpha(1f); }
        });
    }

    private void startRegTimeout() {
        cancelRegTimeout();
        regTimeout = () -> {
            if (!registered && !dashboardShown) {
                setStatus("No response from the SIP server. Check Server, Port and your internet connection.", ERR);
                enableLogin();
            }
        };
        handler.postDelayed(regTimeout, 25000);
    }

    private void cancelRegTimeout() {
        if (regTimeout != null) { handler.removeCallbacks(regTimeout); regTimeout = null; }
    }

    private String friendlyError(String message) {
        String m = message == null ? "" : message.toLowerCase(java.util.Locale.US);
        if (m.contains("forbidden") || m.contains("unauthorized") || m.contains("403") || m.contains("401")) {
            return "Login failed: wrong username or password.";
        }
        if (m.contains("timeout") || m.contains("unreachable") || m.contains("io error") || m.contains("resolve")) {
            return "Cannot reach the server. Check Server, Port and your internet connection.";
        }
        return "Login failed" + (message == null || message.isEmpty() ? "." : ": " + message);
    }

    private void disconnectAndShowLogin(String note) {
        registered = false;
        dashboardShown = false;
        cancelRegTimeout();
        try { if (core != null) { core.stop(); core = null; } } catch (Exception ignored) {}
        activeCall = null;
        callRecording = false;
        buildLoginUi();
        setStatus(note, INFO);
    }

    private void connect(String user, String pass, String host, int portNum) {
        try {
            registered = false;
            dashboardShown = false;
            setStatus("Connecting to SIP server...", INFO);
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
                    if (state == RegistrationState.Ok) {
                        cancelRegTimeout();
                        runOnUiThread(() -> {
                            if (!dashboardShown) {
                                dashboardShown = true;
                                buildCallDashboard();
                                showStatus("SIP account connected successfully.", true);
                            } else {
                                showStatus("SIP registration refreshed.", true);
                            }
                        });
                    } else if (state == RegistrationState.Progress) {
                        setStatus("Registering with the server...", INFO);
                    } else if (state == RegistrationState.Failed) {
                        cancelRegTimeout();
                        setStatus(friendlyError(message), ERR);
                        enableLogin();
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
                        setStatus("Call " + state + ": " + message, INFO);
                    }
                }
            });

            AuthInfo auth = factory.createAuthInfo(user, user, pass, null, null, host);
            core.addAuthInfo(auth);
            Address identity = core.interpretUrl("sip:" + user + "@" + host);
            if (identity == null) {
                setStatus("Invalid SIP server or account address.", ERR);
                enableLogin();
                return;
            }
            String serverUri = "sip:" + host + ":" + portNum + ";transport=udp";
            proxyConfig = core.createProxyConfig();
            proxyConfig.setIdentityAddress(identity);
            proxyConfig.setServerAddr(serverUri);
            proxyConfig.setRoute(serverUri);
            proxyConfig.setRegisterEnabled(true);
            core.addProxyConfig(proxyConfig);
            core.setDefaultProxyConfig(proxyConfig);
            core.start();
            startRegTimeout();
            setStatus("Registration request sent. Waiting for server...", INFO);
        } catch (Exception e) {
            setStatus("Connection error: " + e.getMessage(), ERR);
            enableLogin();
        }
    }

    private void buildCallDashboard() {
        LinearLayout root = screen("☎", "Aamar IP", "Your SIP account is connected");

        LinearLayout account = column();
        account.setPadding(dp(18), dp(18), dp(18), dp(18));
        account.setBackground(rounded(Color.WHITE, Color.rgb(220, 226, 250), 20));
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(-1, -2);
        ap.topMargin = dp(16);
        root.addView(account, ap);

        LinearLayout mainTabs = new LinearLayout(this);
        mainTabs.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams mtp = new LinearLayout.LayoutParams(-1, -2);
        mtp.topMargin = dp(14);
        root.addView(mainTabs, mtp);
        dialTab = actionButton("Dial");
        contactTab = actionButton("Contact");
        mainTabs.addView(dialTab, new LinearLayout.LayoutParams(0, dp(48), 1));
        LinearLayout.LayoutParams ctp = new LinearLayout.LayoutParams(0, dp(48), 1);
        ctp.leftMargin = dp(8);
        mainTabs.addView(contactTab, ctp);
        dialTab.setOnClickListener(v -> showMainTab(true));
        contactTab.setOnClickListener(v -> showMainTab(false));
        account.addView(label("CONNECTED ACCOUNT", 12, Color.GRAY, true));
        TextView userLine = label(sipUsername, 21, navy, true);
        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(-1, -2);
        ulp.topMargin = dp(4);
        account.addView(userLine, ulp);
        account.addView(label(sipDomain + ":" + sipPort + "  •  SIP over UDP", 13, Color.DKGRAY, false));

        dialCard = column();
        dialCard.setPadding(dp(18), dp(20), dp(18), dp(18));
        dialCard.setBackground(rounded(Color.WHITE, Color.rgb(220, 226, 250), 20));
        LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(-1, -2);
        dp.topMargin = dp(16);
        root.addView(dialCard, dp);
        dialCard.addView(label("Call a phone number or extension", 18, navy, true));
        target = new EditText(this);
        target.setSingleLine(true);
        target.setTextSize(20);
        target.setHint("Enter number");
        target.setInputType(3);
        target.setPadding(dp(15), dp(10), dp(15), dp(10));
        target.setBackground(rounded(Color.rgb(245, 247, 255), Color.rgb(203, 213, 239), 14));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-1, dp(58));
        tp.topMargin = dp(14);
        dialCard.addView(target, tp);

        LinearLayout dialModes = new LinearLayout(this);
        dialModes.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams dmp = new LinearLayout.LayoutParams(-1, -2);
        dmp.topMargin = dp(10);
        dialCard.addView(dialModes, dmp);
        Button recentMode = actionButton("Recent");
        Button keypadMode = actionButton("Keypad");
        dialModes.addView(recentMode, new LinearLayout.LayoutParams(0, dp(44), 1));
        LinearLayout.LayoutParams kmp = new LinearLayout.LayoutParams(0, dp(44), 1);
        kmp.leftMargin = dp(7);
        dialModes.addView(keypadMode, kmp);

        LinearLayout recentPanel = column();
        recentPanel.setPadding(dp(10), dp(8), dp(10), dp(8));
        dialCard.addView(recentPanel);
        LinearLayout keypadPanel = column();
        keypadPanel.setVisibility(View.GONE);
        dialCard.addView(keypadPanel);
        String[][] keys = {{"1","2","3"},{"4","5","6"},{"7","8","9"},{"*","0","#"}};
        for (String[] keyRow : keys) {
            LinearLayout rowKeys = new LinearLayout(this);
            rowKeys.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rkp = new LinearLayout.LayoutParams(-1, -2);
            rkp.topMargin = dp(5);
            keypadPanel.addView(rowKeys, rkp);
            for (String key : keyRow) {
                Button kb = actionButton(key);
                rowKeys.addView(kb, new LinearLayout.LayoutParams(0, dp(48), 1));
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
                    entry.setPadding(dp(4), dp(10), dp(4), dp(10));
                    recentPanel.addView(entry);
                }
            }
        });
        keypadMode.setOnClickListener(v -> {
            recentPanel.setVisibility(View.GONE);
            keypadPanel.setVisibility(View.VISIBLE);
        });

        Button call = primaryButton("☎   CALL");
        LinearLayout.LayoutParams cbp = new LinearLayout.LayoutParams(-1, dp(54));
        cbp.topMargin = dp(14);
        dialCard.addView(call, cbp);
        call.setOnClickListener(v -> placeCall());

        Button hang = actionButton("End Call");
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-1, dp(50));
        hp.topMargin = dp(9);
        dialCard.addView(hang, hp);
        hang.setOnClickListener(v -> { if (core != null) core.terminateAllCalls(); });

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
        rp.topMargin = dp(9);
        dialCard.addView(row, rp);
        Button mute = actionButton("Mute");
        Button audio = actionButton("Loudspeaker");
        recordButton = actionButton("Start Recording");
        row.addView(mute, new LinearLayout.LayoutParams(0, dp(50), 1));
        LinearLayout.LayoutParams audp = new LinearLayout.LayoutParams(0, dp(50), 1);
        audp.leftMargin = dp(6);
        row.addView(audio, audp);
        LinearLayout.LayoutParams recp = new LinearLayout.LayoutParams(0, dp(50), 1);
        recp.leftMargin = dp(6);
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
        contactCard.setPadding(dp(18), dp(20), dp(18), dp(18));
        contactCard.setBackground(rounded(Color.WHITE, Color.rgb(220, 226, 250), 20));
        contactCard.setVisibility(View.GONE);
        LinearLayout.LayoutParams ccp = new LinearLayout.LayoutParams(-1, -2);
        ccp.topMargin = dp(16);
        root.addView(contactCard, ccp);
        contactCard.addView(label("Phone contacts", 18, navy, true));
        Button importContacts = primaryButton("Import from phone");
        LinearLayout.LayoutParams icp = new LinearLayout.LayoutParams(-1, dp(50));
        icp.topMargin = dp(12);
        contactCard.addView(importContacts, icp);
        contactList = column();
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
        clp.topMargin = dp(10);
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
        status.setPadding(dp(12), dp(14), dp(12), dp(14));
        status.setBackground(rounded(Color.rgb(224, 248, 228), Color.rgb(151, 224, 160), 16));
        LinearLayout.LayoutParams stp = new LinearLayout.LayoutParams(-1, -2);
        stp.topMargin = dp(14);
        root.addView(status, stp);
        log = label("", 12, Color.DKGRAY, false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(10);
        root.addView(log, lp);

        Button disconnect = actionButton("Disconnect / Log out");
        LinearLayout.LayoutParams xp = new LinearLayout.LayoutParams(-1, dp(48));
        xp.topMargin = dp(16);
        root.addView(disconnect, xp);
        disconnect.setOnClickListener(v -> disconnectAndShowLogin("Disconnected. Sign in to connect again."));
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
                item.setPadding(dp(0), dp(9), dp(0), dp(9));
                item.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout info = column();
                info.addView(label(name == null ? "Unknown contact" : name, 14, navy, true));
                info.addView(label(number == null ? "" : number, 12, Color.GRAY, false));
                item.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
                Button use = actionButton("Dial");
                item.addView(use, new LinearLayout.LayoutParams(-2, dp(42)));
                use.setOnClickListener(v -> {
                    target.setText(number == null ? "" : number);
                    showMainTab(true);
                });
                contactList.addView(item);
                View line = new View(this);
                line.setBackgroundColor(Color.rgb(232, 235, 245));
                contactList.addView(line, new LinearLayout.LayoutParams(-1, dp(1)));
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
                .setPositiveButton("Disconnect", (d, w) -> disconnectAndShowLogin("Disconnected. Sign in to connect again."))
                .show();
        } else {
            super.onBackPressed();
        }
    }

    @Override protected void onDestroy() {
        cancelRegTimeout();
        try { if (core != null) { core.stop(); core = null; } } catch (Exception ignored) {}
        super.onDestroy();
    }
}
