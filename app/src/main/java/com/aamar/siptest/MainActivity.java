package com.aamar.siptest;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.provider.ContactsContract;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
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
    private Call currentCall;
    private Button answerButton;
    private TextView accountState;
    private boolean callRecording = false;
    private String pendingRecordingPath = null;
    private Button recordButton;
    private LinearLayout callPanel, logsList, bookList, favList, suggestBox;
    private TextView callPanelText, addFab, callAvatar, callNameText, callNumberText;
    private String callPeerName = "", callPeerNumber = "";
    private FrameLayout pages;
    private View[] pageViews;
    private TextView[] navItems;
    private EditText bookSearch;
    private int currentTab = 1;
    private final java.util.ArrayList<String[]> contacts = new java.util.ArrayList<>();
    private ProxyConfig proxyConfig;
    private volatile boolean registered = false;
    private boolean speakerEnabled = false;
    private String sipDomain = "";
    private String sipUsername = "";

    private final int navy = Color.rgb(13, 27, 82);
    private final int blue = Color.rgb(0, 105, 245);
    private final int purple = Color.rgb(117, 35, 245);
    private final int page = Color.rgb(239, 243, 255);
    // Dashboard colours follow the phone's light / dark setting (see applyTheme)
    private boolean darkTheme = true;
    private int bgDark = Color.rgb(8, 13, 38);
    private int surface = Color.rgb(20, 28, 70);
    private int muted = Color.rgb(150, 160, 200);
    private int accentLight = Color.rgb(150, 120, 255);
    private int ink = Color.WHITE;
    private int bad = Color.rgb(255, 120, 130);
    private int good = Color.rgb(90, 220, 130);
    private String lastPanelText = "Call in progress";

    private void applyTheme() {
        darkTheme = (getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        if (darkTheme) {
            bgDark = Color.rgb(8, 13, 38); surface = Color.rgb(20, 28, 70); muted = Color.rgb(150, 160, 200);
            accentLight = Color.rgb(150, 120, 255); ink = Color.WHITE;
            bad = Color.rgb(255, 120, 130); good = Color.rgb(90, 220, 130);
        } else {
            bgDark = Color.rgb(239, 243, 255); surface = Color.rgb(221, 228, 249); muted = Color.rgb(88, 98, 140);
            accentLight = Color.rgb(0, 105, 245); ink = navy;
            bad = Color.rgb(200, 40, 60); good = Color.rgb(17, 130, 60);
        }
    }

    private void setSystemBars(int color, boolean lightIcons) {
        getWindow().setStatusBarColor(color);
        getWindow().setNavigationBarColor(color);
        int flags = lightIcons ? (View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR) : 0;
        getWindow().getDecorView().setSystemUiVisibility(flags);
    }

    @Override public void onConfigurationChanged(android.content.res.Configuration cfg) {
        super.onConfigurationChanged(cfg);
        applyTheme();
        if (!dashboardShown) return;
        int tab = currentTab;
        String typed = target == null ? "" : target.getText().toString();
        buildCallDashboard();
        target.setText(typed);
        showTab(tab);
        accountState.setText(registered ? "●  Online" : "●  Offline");
        accountState.setTextColor(registered ? good : bad);
        if (currentCall != null) {
            updateCallPanel(true, lastPanelText);
            if (currentCall.getState() == Call.State.IncomingReceived) answerButton.setVisibility(View.VISIBLE);
            if (callRecording) recordButton.setText("Stop Recording");
        }
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        applyTheme();
        buildLoginUi();
        if (!username.getText().toString().isEmpty() && !password.getText().toString().isEmpty()
                && !server.getText().toString().isEmpty() && !port.getText().toString().isEmpty()) {
            loginButton.performClick();   // saved account: sign in automatically
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 10);
        }
    }

    private static final String KEY_ALIAS = "aamar_sip_password_key";

    /** Encrypts with an AES key that lives in the Android Keystore (never leaves the secure hardware/OS). */
    private String encryptPassword(String plain) {
        try {
            java.security.KeyStore ks = java.security.KeyStore.getInstance("AndroidKeyStore");
            ks.load(null);
            if (!ks.containsAlias(KEY_ALIAS)) {
                javax.crypto.KeyGenerator kg = javax.crypto.KeyGenerator.getInstance(
                        android.security.keystore.KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
                kg.init(new android.security.keystore.KeyGenParameterSpec.Builder(KEY_ALIAS,
                        android.security.keystore.KeyProperties.PURPOSE_ENCRYPT | android.security.keystore.KeyProperties.PURPOSE_DECRYPT)
                        .setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
                        .build());
                kg.generateKey();
            }
            javax.crypto.SecretKey key = (javax.crypto.SecretKey) ks.getKey(KEY_ALIAS, null);
            javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
            c.init(javax.crypto.Cipher.ENCRYPT_MODE, key);
            byte[] ct = c.doFinal(plain.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return android.util.Base64.encodeToString(c.getIV(), android.util.Base64.NO_WRAP) + ":"
                    + android.util.Base64.encodeToString(ct, android.util.Base64.NO_WRAP);
        } catch (Exception e) {
            return null;
        }
    }

    private String decryptPassword(String stored) {
        if (stored == null || !stored.contains(":")) return null;
        try {
            String[] parts = stored.split(":", 2);
            java.security.KeyStore ks = java.security.KeyStore.getInstance("AndroidKeyStore");
            ks.load(null);
            javax.crypto.SecretKey key = (javax.crypto.SecretKey) ks.getKey(KEY_ALIAS, null);
            if (key == null) return null;
            javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
            c.init(javax.crypto.Cipher.DECRYPT_MODE, key, new javax.crypto.spec.GCMParameterSpec(128,
                    android.util.Base64.decode(parts[0], android.util.Base64.NO_WRAP)));
            return new String(c.doFinal(android.util.Base64.decode(parts[1], android.util.Base64.NO_WRAP)),
                    java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }

    // ---------- Several accounts on one phone ----------

    private java.util.List<String[]> loadAccounts() {
        java.util.List<String[]> out = new java.util.ArrayList<>();
        for (String item : getSharedPreferences("accounts", MODE_PRIVATE).getStringSet("items", new java.util.HashSet<String>())) {
            String[] p = item.split("\u0001", 4);
            if (p.length == 4) out.add(p);
        }
        java.util.Collections.sort(out, (x, y) -> x[0].compareTo(y[0]));
        return out;
    }

    private void writeAccounts(java.util.List<String[]> list) {
        java.util.Set<String> set = new java.util.HashSet<>();
        for (String[] a : list) set.add(String.join("\u0001", a));
        getSharedPreferences("accounts", MODE_PRIVATE).edit().putStringSet("items", set).apply();
    }

    private void removeAccount(String user, String host) {
        java.util.List<String[]> keep = new java.util.ArrayList<>();
        for (String[] a : loadAccounts()) if (!(a[0].equals(user) && a[1].equals(host))) keep.add(a);
        writeAccounts(keep);
    }

    private void saveAccount(String user, String host, int portNum, String enc) {
        removeAccount(user, host);
        java.util.List<String[]> all = loadAccounts();
        all.add(new String[]{user, host, String.valueOf(portNum), enc});
        writeAccounts(all);
    }

    private void showAccountMenu() {
        final java.util.List<String[]> list = loadAccounts();
        String[] names = new String[list.size() + 1];
        for (int i = 0; i < list.size(); i++) names[i] = list.get(i)[0] + "  •  " + list.get(i)[1];
        names[list.size()] = "+  Add another account";
        new android.app.AlertDialog.Builder(this)
            .setTitle("Accounts")
            .setItems(names, (d, w) -> {
                if (w == list.size()) {
                    disconnectAndShowLogin("Enter the new account's username and password.");
                    username.setText("");
                    password.setText("");
                    username.requestFocus();
                } else {
                    String[] a = list.get(w);
                    String pw = decryptPassword(a[3]);
                    disconnectAndShowLogin("Switching to " + a[0] + "...");
                    username.setText(a[0]); server.setText(a[1]); port.setText(a[2]);
                    if (pw == null) { password.setText(""); setStatus("Enter the password for " + a[0] + " again.", ERR); return; }
                    password.setText(pw);
                    loginButton.performClick();
                }
            })
            .setNeutralButton("Remove this account", (d, w) -> {
                removeAccount(sipUsername, sipDomain);
                showStatus("Removed " + sipUsername + " from saved accounts.", true);
            })
            .setNegativeButton("Cancel", null)
            .show();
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
        callPanel = null; callPanelText = null; bookList = null; logsList = null; favList = null; suggestBox = null;
        setSystemBars(navy, false);
        LinearLayout root = screen("☎", "Aamar IP", "Connect  •  Call  •  Talk");

        LinearLayout card = column();
        card.setPadding(dp(20), dp(22), dp(20), dp(22));
        card.setBackground(rounded(Color.WHITE, Color.rgb(220, 226, 250), 24));
        card.setElevation(dp(3));
        root.addView(card, new LinearLayout.LayoutParams(-1, -2));

        TextView heading = label("Register new account", 22, navy, true);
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
        remember.setText("Keep me signed in on this phone (password is saved encrypted)");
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
        String savedPass = decryptPassword(prefs.getString("pass", null));
        if (savedPass != null) password.setText(savedPass);

        java.util.List<String[]> saved = loadAccounts();
        if (!saved.isEmpty()) {
            LinearLayout box = column();
            box.addView(label("Saved accounts", 14, navy, true));
            for (String[] a : saved) {
                Button b = actionButton(a[0] + "  •  " + a[1]);
                b.setOnClickListener(v -> {
                    username.setText(a[0]); server.setText(a[1]); port.setText(a[2]);
                    String pw = decryptPassword(a[3]);
                    if (pw == null) { password.setText(""); setStatus("Enter the password for " + a[0] + " again.", ERR); return; }
                    password.setText(pw);
                    loginButton.performClick();
                });
                LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, dp(46));
                bl.topMargin = dp(6);
                box.addView(b, bl);
            }
            LinearLayout.LayoutParams boxp = new LinearLayout.LayoutParams(-1, -2);
            boxp.topMargin = dp(12);
            card.addView(box, 2, boxp);
        }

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
                String enc = encryptPassword(pass);
                if (enc != null) { ed.putString("pass", enc); saveAccount(user, host, portNum, enc); } else ed.remove("pass");
            } else {
                ed.remove("username").remove("server").remove("port").remove("pass");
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

    private final Runnable hideStatus = () -> {
        if (status != null && dashboardShown) status.setVisibility(View.GONE);
    };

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
                if (dashboardShown) {
                    status.setVisibility(View.VISIBLE);
                    handler.removeCallbacks(hideStatus);
                    handler.postDelayed(hideStatus, 6000);
                }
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
        currentCall = null;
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
                    runOnUiThread(() -> {
                        if (accountState == null || state == RegistrationState.Progress) return;
                        boolean on = state == RegistrationState.Ok;
                        accountState.setText(on ? "●  Online" : "●  Offline");
                        accountState.setTextColor(on ? good : bad);
                    });
                    if (state == RegistrationState.Ok) {
                        cancelRegTimeout();
                        runOnUiThread(() -> {
                            if (!dashboardShown) {
                                dashboardShown = true;
                                buildCallDashboard();
                            } else {
                                // already connected: nothing to show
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
                    if (currentCall != null && call != currentCall) {
                        if (state == Call.State.IncomingReceived) call.decline(Reason.Busy);
                        return;
                    }
                    boolean over = state == Call.State.End || state == Call.State.Error || state == Call.State.Released;
                    if (!over) {
                        currentCall = call;
                        callPeerName = peerLabel(call);
                        callPeerNumber = call.getRemoteAddress().getUsername();
                    }
                    boolean ringing = state == Call.State.IncomingReceived || state == Call.State.IncomingEarlyMedia;
                    runOnUiThread(() -> {
                        if (answerButton != null) answerButton.setVisibility(ringing ? View.VISIBLE : View.GONE);
                    });
                    if (ringing) {
                        updateCallPanel(true, "Incoming call");
                    } else if (state == Call.State.StreamsRunning) {
                        activeCall = call;
                        activeName = peerLabel(call);
                        handler.removeCallbacks(callTimer);
                        callTimer.run();
                    } else if (state == Call.State.End || state == Call.State.Error || state == Call.State.Released) {
                        if (callRecording) { try { call.stopRecording(); } catch (Exception ignored) {} }
                        callRecording = false;
                        activeCall = null;
                        currentCall = null;
                        pendingRecordingPath = null;
                        handler.removeCallbacks(callTimer);
                        updateCallPanel(false, null);
                        if (state == Call.State.Error) showStatus("Call failed: " + message, false);
                        else if (state == Call.State.End) showStatus("Call ended", true);
                    } else {
                        if (state == Call.State.OutgoingRinging || state == Call.State.OutgoingEarlyMedia) {
                            updateCallPanel(true, "Ringing ...");
                        } else if (state == Call.State.OutgoingInit || state == Call.State.OutgoingProgress) {
                            updateCallPanel(true, "Calling ...");
                        } else {
                            updateCallPanel(true, "Connecting ...");
                        }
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
            core.setEchoCancellationEnabled(true);
            core.start();
            startRegTimeout();
            setStatus("Registration request sent. Waiting for server...", INFO);
        } catch (Exception e) {
            setStatus("Connection error: " + e.getMessage(), ERR);
            enableLogin();
        }
    }

    // ---------- Dashboard (Logs / Dialpad / Book / Favorites) ----------

    private void buildCallDashboard() {
        setSystemBars(bgDark, !darkTheme);
        log = null;
        LinearLayout root = column();
        root.setBackgroundColor(bgDark);
        FrameLayout frame = new FrameLayout(this);
        frame.addView(root, new FrameLayout.LayoutParams(-1, -1));
        setContentView(frame);

        // Top bar
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(18), dp(12), dp(14), dp(8));
        root.addView(top, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout who = column();
        who.addView(label("Aamar IP", 20, ink, true));
        who.addView(label(sipUsername + "  •  tap to switch ▾", 12, muted, false));
        accountState = label("●  Online", 13, good, true);
        accountState.setPadding(0, 0, dp(12), 0);
        top.addView(who, new LinearLayout.LayoutParams(0, -2, 1));
        who.setOnClickListener(v -> showAccountMenu());
        Button out = new Button(this);
        out.setText("Log out");
        out.setAllCaps(false);
        out.setTextSize(13);
        out.setTextColor(ink);
        out.setMinWidth(0);
        out.setMinimumWidth(0);
        out.setMinHeight(0);
        out.setMinimumHeight(0);
        out.setPadding(dp(16), 0, dp(16), 0);
        out.setBackground(rounded(surface, darkTheme ? Color.rgb(70, 80, 150) : Color.rgb(190, 200, 235), 19));
        top.addView(accountState, new LinearLayout.LayoutParams(-2, -2));
        top.addView(out, new LinearLayout.LayoutParams(-2, dp(38)));
        out.setOnClickListener(v -> {
            getSharedPreferences("sip_login", MODE_PRIVATE).edit().remove("pass").apply();   // Log out forgets the password
            disconnectAndShowLogin("Logged out. Sign in to connect again.");
        });

        status = label("●  Connected and ready", 12, ink, false);
        status.setPadding(dp(12), dp(8), dp(12), dp(8));
        LinearLayout.LayoutParams stp = new LinearLayout.LayoutParams(-1, -2);
        stp.leftMargin = dp(16);
        stp.rightMargin = dp(16);
        stp.bottomMargin = dp(6);
        status.setVisibility(View.GONE);   // shown only briefly when something happens
        root.addView(status, stp);

        // Full-screen call page (only visible while a call is active)
        callPanel = column();
        callPanel.setGravity(Gravity.CENTER_HORIZONTAL);
        callPanel.setPadding(dp(24), dp(72), dp(24), dp(36));
        callPanel.setBackground(gradient(blue, purple, 0));
        callPanel.setClickable(true);   // taps must not reach the dialpad underneath
        callPanel.setVisibility(View.GONE);
        frame.addView(callPanel, new FrameLayout.LayoutParams(-1, -1));

        callAvatar = label("?", 44, Color.WHITE, true);
        callAvatar.setGravity(Gravity.CENTER);
        GradientDrawable av = new GradientDrawable();
        av.setShape(GradientDrawable.OVAL);
        av.setColor(Color.argb(70, 255, 255, 255));
        callAvatar.setBackground(av);
        callPanel.addView(callAvatar, new LinearLayout.LayoutParams(dp(120), dp(120)));

        callNameText = label("", 28, Color.WHITE, true);
        callNameText.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams ntp = new LinearLayout.LayoutParams(-1, -2);
        ntp.topMargin = dp(22);
        callPanel.addView(callNameText, ntp);
        callNumberText = label("", 16, Color.argb(210, 255, 255, 255), false);
        callNumberText.setGravity(Gravity.CENTER);
        callPanel.addView(callNumberText, new LinearLayout.LayoutParams(-1, -2));
        callPanelText = label("Call in progress", 18, Color.WHITE, true);
        callPanelText.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams ctp = new LinearLayout.LayoutParams(-1, -2);
        ctp.topMargin = dp(14);
        callPanel.addView(callPanelText, ctp);

        callPanel.addView(new View(this), new LinearLayout.LayoutParams(-1, 0, 1));   // pushes the buttons to the bottom

        LinearLayout callRow = new LinearLayout(this);
        callRow.setOrientation(LinearLayout.HORIZONTAL);
        callPanel.addView(callRow, new LinearLayout.LayoutParams(-1, -2));
        Button mute = actionButton("Mute");
        Button audio = actionButton("Loudspeaker");
        recordButton = actionButton("Start Recording");
        Button[] callButtons = {mute, audio, recordButton};
        for (int i2 = 0; i2 < callButtons.length; i2++) {
            callButtons[i2].setTextSize(13);
            callButtons[i2].setPadding(dp(4), 0, dp(4), 0);
            callButtons[i2].setMinWidth(0);
            callButtons[i2].setMinimumWidth(0);
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, dp(56), 1);
            if (i2 > 0) bp.leftMargin = dp(8);
            callRow.addView(callButtons[i2], bp);
        }

        answerButton = actionButton("Answer");
        answerButton.setBackground(rounded(Color.rgb(22, 168, 117), 0, 28));
        answerButton.setTextColor(Color.WHITE);
        answerButton.setTextSize(17);
        answerButton.setVisibility(View.GONE);
        answerButton.setOnClickListener(v -> answerCall());
        LinearLayout.LayoutParams anp = new LinearLayout.LayoutParams(-1, dp(60));
        anp.topMargin = dp(18);
        callPanel.addView(answerButton, anp);

        Button end = actionButton("End Call");
        end.setBackground(rounded(Color.rgb(226, 62, 87), 0, 28));
        end.setTextColor(Color.WHITE);
        end.setTextSize(17);
        LinearLayout.LayoutParams enp = new LinearLayout.LayoutParams(-1, dp(60));
        enp.topMargin = dp(12);
        callPanel.addView(end, enp);

        mute.setOnClickListener(v -> {
            if (core != null) {
                core.setMicEnabled(!core.isMicEnabled());
                mute.setText(core.isMicEnabled() ? "Mute" : "Unmute");
            }
        });
        audio.setOnClickListener(v -> {
            toggleAudio();
            audio.setText(speakerEnabled ? "Earpiece" : "Loudspeaker");
        });
        recordButton.setOnClickListener(v -> toggleRecording());
        end.setOnClickListener(v -> { if (core != null) core.terminateAllCalls(); });

        // Pages
        pages = new FrameLayout(this);
        root.addView(pages, new LinearLayout.LayoutParams(-1, 0, 1));

        ScrollView logsScroll = new ScrollView(this);
        logsList = column();
        logsList.setPadding(dp(18), dp(6), dp(18), dp(16));
        logsScroll.addView(logsList, new FrameLayout.LayoutParams(-1, -2));

        View dialPage = buildDialPage();

        LinearLayout bookPage = column();
        LinearLayout bookHead = new LinearLayout(this);
        bookHead.setOrientation(LinearLayout.HORIZONTAL);
        bookHead.setGravity(Gravity.CENTER_VERTICAL);
        bookHead.setPadding(dp(18), dp(4), dp(18), dp(8));
        bookHead.addView(label("Book", 22, ink, true), new LinearLayout.LayoutParams(-2, -2));
        bookSearch = new EditText(this);
        bookSearch.setSingleLine(true);
        bookSearch.setTextSize(14);
        bookSearch.setHint("Search contacts");
        bookSearch.setHintTextColor(muted);
        bookSearch.setTextColor(ink);
        bookSearch.setPadding(dp(14), 0, dp(14), 0);
        bookSearch.setBackground(rounded(surface, 0, 20));
        LinearLayout.LayoutParams bsp = new LinearLayout.LayoutParams(0, dp(42), 1);
        bsp.leftMargin = dp(14);
        bookHead.addView(bookSearch, bsp);
        bookSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable e) { refreshBook(); }
        });
        bookPage.addView(bookHead, new LinearLayout.LayoutParams(-1, -2));
        ScrollView bookScroll = new ScrollView(this);
        bookList = column();
        bookList.setPadding(dp(18), dp(2), dp(18), dp(90));
        bookScroll.addView(bookList, new FrameLayout.LayoutParams(-1, -2));
        bookPage.addView(bookScroll, new LinearLayout.LayoutParams(-1, 0, 1));

        ScrollView favScroll = new ScrollView(this);
        favList = column();
        favList.setPadding(dp(18), dp(6), dp(18), dp(16));
        favScroll.addView(favList, new FrameLayout.LayoutParams(-1, -2));

        pageViews = new View[]{logsScroll, dialPage, bookPage, favScroll};
        for (View p : pageViews) pages.addView(p, new FrameLayout.LayoutParams(-1, -1));

        // "+" button (adds a contact in the phone's Contacts app)
        TextView add = label("+", 30, Color.WHITE, false);
        add.setGravity(Gravity.CENTER);
        add.setBackground(gradient(blue, purple, 28));
        add.setElevation(dp(4));
        FrameLayout.LayoutParams ap = new FrameLayout.LayoutParams(dp(56), dp(56), Gravity.BOTTOM | Gravity.END);
        ap.rightMargin = dp(20);
        ap.bottomMargin = dp(20);
        addFab = add;
        pages.addView(add, ap);
        add.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI));
            } catch (Exception e) {
                showStatus("Could not open the Contacts app.", false);
            }
        });

        // Bottom navigation
        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setBackgroundColor(surface);
        String[] names = {"LOGS", "DIALPAD", "BOOK", "FAVORITES"};
        navItems = new TextView[4];
        for (int i = 0; i < 4; i++) {
            TextView t = label(names[i], 11, muted, true);
            t.setGravity(Gravity.CENTER);
            t.setLetterSpacing(0.08f);
            t.setPadding(0, dp(16), 0, dp(16));
            final int idx = i;
            t.setOnClickListener(v -> showTab(idx));
            navItems[i] = t;
            nav.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        }
        root.addView(nav, new LinearLayout.LayoutParams(-1, -2));

        // Keep content clear of the system bars (Android 15 edge-to-edge)
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets;
        });
        root.requestApplyInsets();

        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
            loadPhoneContacts();
        }
        showTab(1);
    }

    private View buildDialPage() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout col = column();
        col.setPadding(dp(18), dp(4), dp(18), dp(12));
        col.setGravity(Gravity.BOTTOM);
        scroll.addView(col, new FrameLayout.LayoutParams(-1, -2));

        suggestBox = column();
        col.addView(suggestBox, new LinearLayout.LayoutParams(-1, -2));

        target = new EditText(this);
        target.setSingleLine(true);
        target.setTextSize(30);
        target.setGravity(Gravity.CENTER);
        target.setTextColor(ink);
        android.text.SpannableString hint = new android.text.SpannableString("Enter number");
        hint.setSpan(new android.text.style.RelativeSizeSpan(0.6f), 0, hint.length(), 0);
        target.setHint(hint);
        target.setHintTextColor(muted);
        target.setInputType(InputType.TYPE_CLASS_PHONE);
        target.setShowSoftInputOnFocus(false);   // use the on-screen keypad
        target.setCursorVisible(false);
        target.setBackground(null);
        target.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable e) { refreshSuggestions(e.toString()); }
        });
        col.addView(target, new LinearLayout.LayoutParams(-1, dp(64)));

        String[][] keys = {{"1", ""}, {"2", "ABC"}, {"3", "DEF"}, {"4", "GHI"}, {"5", "JKL"}, {"6", "MNO"},
                {"7", "PQRS"}, {"8", "TUV"}, {"9", "WXYZ"}, {"*", ""}, {"0", "+"}, {"#", ""}};
        for (int r = 0; r < 4; r++) {
            LinearLayout rowKeys = new LinearLayout(this);
            rowKeys.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rkp = new LinearLayout.LayoutParams(-1, dp(76));
            rkp.topMargin = dp(6);
            col.addView(rowKeys, rkp);
            for (int c = 0; c < 3; c++) {
                String[] k = keys[r * 3 + c];
                LinearLayout.LayoutParams kp = new LinearLayout.LayoutParams(0, -1, 1);
                kp.leftMargin = dp(4);
                kp.rightMargin = dp(4);
                rowKeys.addView(centered(keyView(k[0], k[1]), 72), kp);
            }
        }

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams acp = new LinearLayout.LayoutParams(-1, dp(84));
        acp.topMargin = dp(10);
        col.addView(actions, acp);

        Button call = circleButton("☎\uFE0E", true, 72);
        call.setTextSize(26);
        call.setOnClickListener(v -> placeCall());
        Button back = circleButton("⌫", false, 60);
        back.setTextSize(20);
        back.setOnClickListener(v -> {
            Editable e = target.getText();
            if (e.length() > 0) e.delete(e.length() - 1, e.length());
        });
        back.setOnLongClickListener(v -> { target.setText(""); return true; });
        actions.addView(new View(this), new LinearLayout.LayoutParams(0, -1, 1));   // keeps the call button centred
        actions.addView(centered(call, 72), new LinearLayout.LayoutParams(0, -1, 1));
        actions.addView(centered(back, 60), new LinearLayout.LayoutParams(0, -1, 1));
        return scroll;
    }

    private FrameLayout centered(View v, int sizeDp) {
        FrameLayout f = new FrameLayout(this);
        f.addView(v, new FrameLayout.LayoutParams(dp(sizeDp), dp(sizeDp), Gravity.CENTER));
        return f;
    }

    private Button circleButton(String text, boolean primary, int sizeDp) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(primary ? Color.WHITE : ink);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setPadding(0, 0, 0, 0);
        GradientDrawable d = primary
                ? new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{blue, purple})
                : new GradientDrawable();
        if (!primary) d.setColor(surface);
        d.setShape(GradientDrawable.OVAL);
        b.setBackground(d);
        return b;
    }

    private View keyView(String digit, String letters) {
        LinearLayout k = column();
        k.setGravity(Gravity.CENTER);
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(surface);
        k.setBackground(circle);
        k.setClickable(true);
        TextView d = label(digit, 28, ink, false);
        d.setIncludeFontPadding(false);
        k.addView(d, new LinearLayout.LayoutParams(-2, -2));
        if (!letters.isEmpty()) {
            TextView l = label(letters, 10, muted, true);
            l.setLetterSpacing(0.12f);
            k.addView(l, new LinearLayout.LayoutParams(-2, -2));
        }
        k.setOnClickListener(v -> target.append(digit));
        if (digit.equals("0")) {
            k.setOnLongClickListener(v -> { target.append("+"); return true; });
        }
        return k;
    }

    private void showTab(int i) {
        currentTab = i;
        for (int p = 0; p < pageViews.length; p++) pageViews[p].setVisibility(p == i ? View.VISIBLE : View.GONE);
        for (int n = 0; n < navItems.length; n++) navItems[n].setTextColor(n == i ? accentLight : muted);
        if (addFab != null) addFab.setVisibility(i == 2 ? View.VISIBLE : View.GONE);
        if (i == 0) refreshLogs();
        if (i == 2) refreshBook();
        if (i == 3) refreshFavs();
    }

    private String t9(String name) {
        String[] groups = {"abc", "def", "ghi", "jkl", "mno", "pqrs", "tuv", "wxyz"};
        StringBuilder sb = new StringBuilder();
        String n = name == null ? "" : name.toLowerCase(java.util.Locale.US);
        for (int i = 0; i < n.length(); i++) {
            char ch = n.charAt(i);
            for (int g = 0; g < groups.length; g++) {
                if (groups[g].indexOf(ch) >= 0) { sb.append((char) ('2' + g)); break; }
            }
        }
        return sb.toString();
    }

    private String digitsOf(String s) {
        return s == null ? "" : s.replaceAll("[^0-9]", "");
    }

    private String nameFor(String number) {
        String d = digitsOf(number);
        if (d.length() < 6) return null;
        String tail = d.length() > 9 ? d.substring(d.length() - 9) : d;
        for (String[] c : contacts) {
            if (digitsOf(c[1]).endsWith(tail)) return c[0];
        }
        return null;
    }

    private void refreshSuggestions(String typed) {
        if (suggestBox == null) return;
        suggestBox.removeAllViews();
        String d = digitsOf(typed);
        if (d.isEmpty()) return;
        int shown = 0;
        for (String[] c : contacts) {
            if (t9(c[0]).contains(d) || digitsOf(c[1]).contains(d)) {
                suggestBox.addView(contactRow(c[0], c[1], false));
                if (++shown >= 3) break;
            }
        }
    }

    private int avatarColor(String name) {
        int[] palette = {Color.rgb(0, 105, 245), Color.rgb(117, 35, 245), Color.rgb(60, 70, 190),
                Color.rgb(30, 120, 210), Color.rgb(140, 70, 220)};
        return palette[Math.abs((name == null ? 0 : name.hashCode()) % palette.length)];
    }

    private View contactRow(String name, String number, boolean withStar) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(7), 0, dp(7));
        String shown = (name == null || name.isEmpty()) ? number : name;
        TextView avatar = label(shown.isEmpty() ? "?" : shown.substring(0, 1).toUpperCase(), 17, Color.WHITE, true);
        avatar.setGravity(Gravity.CENTER);
        GradientDrawable oval = new GradientDrawable();
        oval.setShape(GradientDrawable.OVAL);
        oval.setColor(avatarColor(shown));
        avatar.setBackground(oval);
        row.addView(avatar, new LinearLayout.LayoutParams(dp(44), dp(44)));
        LinearLayout info = column();
        info.addView(label(shown, 15, ink, true));
        info.addView(label(number == null ? "" : number, 12, muted, false));
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(0, -2, 1);
        ip.leftMargin = dp(12);
        row.addView(info, ip);
        if (withStar) {
            TextView star = label(isFav(number) ? "★" : "☆", 24, accentLight, false);
            star.setPadding(dp(10), dp(4), dp(4), dp(4));
            star.setOnClickListener(v -> {
                toggleFav(name, number);
                star.setText(isFav(number) ? "★" : "☆");
            });
            row.addView(star, new LinearLayout.LayoutParams(-2, -2));
        }
        row.setOnClickListener(v -> {
            target.setText(number == null ? "" : number);
            target.setSelection(target.length());
            showTab(1);
        });
        return row;
    }

    private java.util.Set<String> favSet() {
        return new java.util.HashSet<>(getSharedPreferences("favorites", MODE_PRIVATE)
                .getStringSet("items", new java.util.HashSet<String>()));
    }

    private boolean isFav(String number) {
        String d = digitsOf(number);
        for (String f : favSet()) {
            String[] p = f.split("\u0001", 2);
            if (digitsOf(p[0]).equals(d)) return true;
        }
        return false;
    }

    private void toggleFav(String name, String number) {
        java.util.Set<String> set = favSet();
        String d = digitsOf(number);
        String existing = null;
        for (String f : set) {
            if (digitsOf(f.split("\u0001", 2)[0]).equals(d)) { existing = f; break; }
        }
        if (existing != null) set.remove(existing);
        else set.add(number + "\u0001" + (name == null ? "" : name));
        getSharedPreferences("favorites", MODE_PRIVATE).edit().putStringSet("items", set).apply();
        if (currentTab == 3) refreshFavs();
    }

    private void refreshFavs() {
        if (favList == null) return;
        favList.removeAllViews();
        java.util.Set<String> set = favSet();
        if (set.isEmpty()) {
            favList.addView(label("No favorites yet. Open Book and tap ☆ next to a contact.", 13, muted, false));
            return;
        }
        for (String f : set) {
            String[] p = f.split("\u0001", 2);
            favList.addView(contactRow(p.length > 1 ? p[1] : "", p[0], true));
        }
    }

    private void refreshLogs() {
        if (logsList == null) return;
        logsList.removeAllViews();
        CallLog[] logs = core != null ? core.getCallLogs() : new CallLog[0];
        if (logs == null || logs.length == 0) {
            logsList.addView(label("No recent calls yet.", 13, muted, false));
            return;
        }
        java.text.SimpleDateFormat fmt = new java.text.SimpleDateFormat("dd MMM, hh:mm a", java.util.Locale.US);
        int count = 0;
        for (CallLog item : logs) {
            if (count++ >= 100) break;
            String number = "";
            try {
                if (item.getRemoteAddress() != null && item.getRemoteAddress().getUsername() != null) {
                    number = item.getRemoteAddress().getUsername();
                }
            } catch (Exception ignored) {}
            boolean outgoing = item.getDir() == Call.Dir.Outgoing;
            boolean missed = item.getStatus() == Call.Status.Missed;
            String name = nameFor(number);
            int secs = item.getDuration();
            String when = fmt.format(new java.util.Date(item.getStartDate() * 1000L));
            String detail = (outgoing ? "↗ Outgoing" : (missed ? "↙ Missed" : "↙ Incoming"))
                    + "  •  " + when + (secs > 0 ? "  •  " + (secs / 60) + ":" + String.format(java.util.Locale.US, "%02d", secs % 60) : "");
            final String num = number;
            LinearLayout row = column();
            row.setPadding(0, dp(9), 0, dp(9));
            row.addView(label(name != null ? name : (num.isEmpty() ? "Unknown" : num), 15, missed ? bad : ink, true));
            row.addView(label(detail, 12, muted, false));
            row.setOnClickListener(v -> {
                target.setText(num);
                target.setSelection(target.length());
                showTab(1);
            });
            logsList.addView(row);
        }
    }

    private void refreshBook() {
        if (bookList == null) return;
        bookList.removeAllViews();
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            bookList.addView(label("Allow access to show your phone contacts here. Contacts stay on this phone.", 13, muted, false));
            Button allow = primaryButton("Allow contacts access");
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(-1, dp(50));
            alp.topMargin = dp(12);
            bookList.addView(allow, alp);
            allow.setOnClickListener(v -> requestPermissions(new String[]{Manifest.permission.READ_CONTACTS}, 20));
            return;
        }
        if (contacts.isEmpty()) {
            bookList.addView(label("No phone contacts found.", 13, muted, false));
            return;
        }
        String q = bookSearch == null ? "" : bookSearch.getText().toString().trim().toLowerCase(java.util.Locale.US);
        int shown = 0;
        for (String[] c : contacts) {
            if (!q.isEmpty() && !(c[0] + " " + c[1]).toLowerCase(java.util.Locale.US).contains(q)) continue;
            bookList.addView(contactRow(c[0], c[1], true));
            if (++shown >= 200) break;
        }
        if (shown == 0) bookList.addView(label("No matching contacts.", 13, muted, false));
    }

    private void loadPhoneContacts() {
        contacts.clear();
        Cursor cursor = null;
        try {
            cursor = getContentResolver().query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER},
                null, null, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC");
            java.util.HashSet<String> seen = new java.util.HashSet<>();
            while (cursor != null && cursor.moveToNext()) {
                String name = cursor.getString(0);
                String number = cursor.getString(1);
                if (number == null || number.trim().isEmpty()) continue;
                if (!seen.add(digitsOf(number))) continue;
                contacts.add(new String[]{name == null ? "" : name, number.trim()});
            }
        } catch (Exception e) {
            showStatus("Could not read contacts: " + e.getMessage(), false);
        } finally {
            if (cursor != null) cursor.close();
        }
        if (bookList != null && currentTab == 2) refreshBook();
    }

    private String activeName = "";

    private String peerLabel(Call call) {
        String num = call.getRemoteAddress().getUsername();
        String name = nameFor(num);
        return name != null ? name : num;
    }

    private final Runnable callTimer = new Runnable() {
        @Override public void run() {
            if (activeCall == null) return;
            int d = activeCall.getDuration();
            updateCallPanel(true, String.format(java.util.Locale.US, "On call  •  %02d:%02d", d / 60, d % 60));
            handler.postDelayed(this, 1000);
        }
    };

    private void updateCallPanel(boolean show, String text) {
        runOnUiThread(() -> {
            if (callPanel != null) callPanel.setVisibility(show ? View.VISIBLE : View.GONE);
            if (text != null) lastPanelText = text;
            if (text != null && callPanelText != null) callPanelText.setText(text);
            if (show && callNameText != null) {
                callNameText.setText(callPeerName);
                callNumberText.setText(callPeerName.equals(callPeerNumber) ? "" : callPeerNumber);
                callAvatar.setText(!callPeerName.isEmpty() && Character.isLetter(callPeerName.charAt(0))
                        ? callPeerName.substring(0, 1).toUpperCase() : "☎\uFE0E");
            }
            if (!show) {
                if (recordButton != null) recordButton.setText("Start Recording");
                if (currentTab == 0) refreshLogs();
            }
        });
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
            if (currentCall != null) {
                showStatus("A call is already in progress.", false);
                return;
            }
            String number = target.getText().toString().replaceAll("[^0-9+*#]", "");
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
            pendingRecordingPath = newRecordingPath();
            if (pendingRecordingPath != null) params.setRecordFile(pendingRecordingPath);
            core.inviteAddressWithParams(destination, params);
            showStatus("Calling " + number + "...", true);
        } catch (Exception e) {
            showStatus("Call error: " + e.getMessage(), false);
        }
    }

    private String newRecordingPath() {
        java.io.File dir = new java.io.File(getExternalFilesDir(android.os.Environment.DIRECTORY_MUSIC), "AamarIP");
        if (!dir.exists() && !dir.mkdirs()) return null;
        String stamp = new java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(new java.util.Date());
        return new java.io.File(dir, "AamarIP_" + stamp + ".wav").getAbsolutePath();
    }

    private void answerCall() {
        if (core == null || currentCall == null) return;
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 10);
            return;
        }
        try {
            CallParams params = core.createCallParams(currentCall);
            if (params == null) {
                showStatus("Could not answer the call.", false);
                return;
            }
            pendingRecordingPath = newRecordingPath();
            if (pendingRecordingPath != null) params.setRecordFile(pendingRecordingPath);
            currentCall.acceptWithParams(params);
            answerButton.setVisibility(View.GONE);
        } catch (Exception e) {
            showStatus("Could not answer: " + e.getMessage(), false);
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

    @Override protected void onResume() {
        super.onResume();
        if (dashboardShown && checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
            loadPhoneContacts();
        }
    }

    @Override public void onBackPressed() {
        if (dashboardShown) {
            moveTaskToBack(true);   // leave the app but stay connected; Log out is the only way to sign out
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
