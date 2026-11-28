package com.takprog.scrollguard

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

// ============================================================================
// 1. MAIN ACTIVITY (Permission Setup + Manual Task Trigger)
// ============================================================================
class MainActivity : Activity() {

    private lateinit var statusText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(56, 80, 56, 56)
            setBackgroundColor(0xFF0D1117.toInt())
        }

        val title = TextView(this).apply {
            text = "Takprog ScrollGuard"
            textSize = 24f
            setTextColor(0xFFFFFFFF.toInt())
            setPadding(0, 0, 0, 16)
        }

        val subtitle = TextView(this).apply {
            text = "10s Instagram/YouTube Scroll -> Petlja Task Lock -> 2m Reward"
            textSize = 13f
            setTextColor(0xFF8B949E.toInt())
            setPadding(0, 0, 0, 40)
        }

        statusText = TextView(this).apply {
            textSize = 14f
            setTextColor(0xFF58A6FF.toInt())
            setPadding(0, 0, 0, 40)
        }

        val btnOverlay = Button(this).apply {
            text = "1. Grant 'Appear on Top' Permission"
            setOnClickListener {
                if (!Settings.canDrawOverlays(this@MainActivity)) {
                    startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:$packageName")
                        )
                    )
                } else {
                    Toast.makeText(context, "Overlay permission already active!", Toast.LENGTH_SHORT).show()
                }
            }
        }

        val btnAccessibility = Button(this).apply {
            text = "2. Enable ScrollGuard Accessibility Service"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }

        val btnManualTrigger = Button(this).apply {
            text = "Trigger Coding Task Manually Now"
            setOnClickListener {
                if (!Settings.canDrawOverlays(this@MainActivity)) {
                    Toast.makeText(context, "Grant 'Appear on Top' permission first!", Toast.LENGTH_LONG).show()
                } else {
                    OverlayLockEngine.showLockScreen(applicationContext)
                }
            }
        }

        root.addView(title)
        root.addView(subtitle)
        root.addView(statusText)
        root.addView(btnOverlay)
        root.addView(btnAccessibility)
        root.addView(btnManualTrigger)
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        val hasOverlay = Settings.canDrawOverlays(this)
        statusText.text = if (hasOverlay) {
            "Status: Overlay permission granted. Enable Accessibility Service or tap Manual Trigger below."
        } else {
            "Status: Step 1 required — Grant 'Appear on Top' permission."
        }
    }
}

// ============================================================================
// 2. ACCESSIBILITY SERVICE (Monitors Instagram & YouTube + 10s & 2m Timers)
// ============================================================================
class ScrollGuardService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private val blockedApps = setOf(
        "com.instagram.android",
        "com.google.android.youtube"
    )

    private var currentForegroundPkg: String = ""
    private var accumulatedScrollMs: Long = 0L
    private var rewardCooldownEndTime: Long = 0L

    private val ticker = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis()
            val isTargetApp = blockedApps.contains(currentForegroundPkg)

            if (isTargetApp && !OverlayLockEngine.isLocked) {
                if (now >= rewardCooldownEndTime) {
                    accumulatedScrollMs += 1000L
                    if (accumulatedScrollMs >= 10_000L) { // 10 seconds limit reached
                        accumulatedScrollMs = 0L
                        OverlayLockEngine.showLockScreen(this@ScrollGuardService) {
                            // Callback executed when user solves all test cases:
                            // Grant 2 minutes (120,000 ms) of free scrolling
                            rewardCooldownEndTime = System.currentTimeMillis() + 120_000L
                            accumulatedScrollMs = 0L
                        }
                    }
                }
            } else if (!isTargetApp) {
                accumulatedScrollMs = 0L
            }

            handler.postDelayed(this, 1000L)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        serviceInfo = AccessibilityServiceInfo().apply {
            eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                         AccessibilityEvent.TYPE_VIEW_SCROLLED
            feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            notificationTimeout = 100
        }
        handler.post(ticker)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return
        if (pkg == packageName) return
        currentForegroundPkg = pkg
    }

    override fun onInterrupt() {
        handler.removeCallbacks(ticker)
    }

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        super.onDestroy()
    }
}

// ============================================================================
// 3. SYSTEM OVERLAY LOCK ENGINE + PETLJA TAKPROG JUDGE (Posts #29 & #30)
// ============================================================================
object OverlayLockEngine {

    var isLocked = false
        private set

    private var lockWebView: WebView? = null
    private var onSolvedCallback: (() -> Unit)? = null

    @SuppressLint("SetJavaScriptEnabled")
    fun showLockScreen(context: Context, onSolved: (() -> Unit)? = null) {
        if (isLocked || !Settings.canDrawOverlays(context)) return
        isLocked = true
        onSolvedCallback = onSolved

        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            PixelFormat.OPAQUE
        ).apply {
            gravity = Gravity.CENTER
        }

        val webView = WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            addJavascriptInterface(JudgeBridge(context, wm), "AndroidBridge")
            loadDataWithBaseURL(null, JUDGE_HTML, "text/html", "UTF-8", null)
        }

        lockWebView = webView
        wm.addView(webView, params)
    }

    private class JudgeBridge(
        private val context: Context,
        private val wm: WindowManager
    ) {
        @JavascriptInterface
        fun unlockAndStartCooldown() {
            Handler(Looper.getMainLooper()).post {
                lockWebView?.let {
                    wm.removeView(it)
                    lockWebView = null
                }
                isLocked = false
                onSolvedCallback?.invoke()
                Toast.makeText(
                    context,
                    "Correct! Unlocked for 2 minutes.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private const val JUDGE_HTML = """
<!DOCTYPE html>
<html>
<head>
<meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
<style>
  * { box-sizing: border-box; font-family: system-ui, -apple-system, sans-serif; }
  body { margin: 0; padding: 16px; background: #0d1117; color: #e6edf3; }
  .badge { display: inline-block; background: #da3633; color: #fff; font-size: 11px; font-weight: 700; padding: 4px 8px; border-radius: 4px; text-transform: uppercase; }
  .source { color: #58a6ff; font-size: 12px; margin-top: 6px; }
  h2 { margin: 8px 0; font-size: 19px; }
  .desc { background: #161b22; border: 1px solid #30363d; padding: 12px; border-radius: 8px; font-size: 13px; line-height: 1.5; margin-bottom: 12px; }
  .io-box { font-family: monospace; background: #010409; padding: 8px; border-radius: 6px; font-size: 12px; color: #79c0ff; margin-top: 8px; white-space: pre-wrap; }
  textarea { width: 100%; height: 210px; background: #010409; color: #e6edf3; border: 1px solid #30363d; border-radius: 8px; padding: 12px; font-family: monospace; font-size: 13px; resize: none; }
  .row { display: flex; gap: 8px; margin-top: 10px; }
  button { flex: 1; padding: 13px; border: none; border-radius: 8px; font-weight: 700; font-size: 14px; cursor: pointer; }
  .btn-run { background: #238636; color: #fff; }
  .btn-next { background: #21262d; color: #c9d1d9; border: 1px solid #30363d; flex: 0.45; }
  #verdict { margin-top: 12px; font-family: monospace; font-size: 12px; background: #161b22; padding: 10px; border-radius: 8px; border: 1px solid #30363d; white-space: pre-wrap; }
</style>
</head>
<body>
  <span class="badge">Scroll Limit Reached — Solve to Unlock (2m)</span>
  <div class="source" id="taskSource"></div>
  <h2 id="taskTitle"></h2>
  <div class="desc">
    <div id="taskStatement"></div>
    <div class="io-box" id="taskSample"></div>
  </div>
  <div style="font-size:12px;color:#8b949e;margin-bottom:6px;">
    Write function <code>solve(input)</code> returning the exact output string:
  </div>
  <textarea id="codeEditor" spellcheck="false"></textarea>
  <div class="row">
    <button class="btn-run" onclick="gradeSolution()">Run &amp; Check 4 Test Cases</button>
    <button class="btn-next" onclick="pickRandomTask()">Swap Task</button>
  </div>
  <div id="verdict">Waiting for submission...</div>

<script>
const TASKS = [
  {
    title: "1. Najveci NZD nakon izbacivanja (max_nzd)",
    source: "Petlja Takprog - Post #30 (Tezi zadatak)",
    statement: "Dat je niz od N prirodnih brojeva (prvi red N, drugi red N brojeva). Izbaci tacno jedan broj iz niza tako da NZD (GCD) preostalih N-1 brojeva bude sto veci.",
    sample: "Ulaz:\\n4\\n12 15 18 7\\nIzlaz:\\n3",
    starter: "function solve(input) {\n  const nums = input.trim().split(/\\s+/).map(Number);\n  const n = nums[0];\n  const a = nums.slice(1);\n  // Vrati maksimalni NZD nakon izbacivanja jednog elementa\n  \n}",
    tests: [
      { inp: "4\n12 15 18 7", out: "3" },
      { inp: "3\n14 21 35", out: "14" },
      { inp: "5\n6 10 15 12 24", out: "3" },
      { inp: "4\n100 200 300 17", out: "100" }
    ]
  },
  {
    title: "2. Secenje stabala (secenje - Binarna pretraga)",
    source: "Petlja Takprog - Post #30 (Tezi zadatak)",
    statement: "Dato je N i potrebna kolicina drveta M (u prvom redu), a u drugom visine N stabala. Odredi maksimalnu celobrojnu visinu testere H tako da zbir odsecenih delova max(0, visina - H) bude bar M.",
    sample: "Ulaz:\\n4 7\\n20 15 10 17\\nIzlaz:\\n15",
    starter: "function solve(input) {\n  const d = input.trim().split(/\\s+/).map(Number);\n  const n = d[0], m = d[1], trees = d.slice(2);\n  // Binarna pretraga za visinu testere H\n  \n}",
    tests: [
      { inp: "4 7\n20 15 10 17", out: "15" },
      { inp: "5 20\n4 42 40 26 46", out: "36" },
      { inp: "3 10\n10 10 10", out: "6" },
      { inp: "4 1\n5 5 5 8", out: "7" }
    ]
  },
  {
    title: "3. Broj podnizova deljivih sa K (prefiksne_sume)",
    source: "Petlja Takprog - Post #29 (Tezi zadatak)",
    statement: "Dat je niz od N celih brojeva i broj K (prvi red N i K, drugi red N brojeva). Izracunaj koliko uzastopnih podnizova ima zbir koji je deljiv sa K.",
    sample: "Ulaz:\\n6 5\\n4 5 0 -2 -3 1\\nIzlaz:\\n7",
    starter: "function solve(input) {\n  const d = input.trim().split(/\\s+/).map(Number);\n  const n = d[0], k = d[1], a = d.slice(2);\n  // Koristi ostatke prefiksnih suma pri deljenju sa K\n  \n}",
    tests: [
      { inp: "6 5\n4 5 0 -2 -3 1", out: "7" },
      { inp: "4 3\n3 3 3 3", out: "10" },
      { inp: "5 4\n1 2 3 4 5", out: "4" },
      { inp: "3 7\n1 2 3", out: "0" }
    ]
  },
  {
    title: "4. Topovi na sahovskoj tabli (topovi)",
    source: "Petlja Takprog - Post #30 (Tezi zadatak)",
    statement: "Na tabli N x N postavljeno je M topova. Prvi red sadrzi N i M, a narednih M redova koordinate (r, c) svakog topa. Ispisi koliko polja na tabli NIJE napadnuto nijednim topom.",
    sample: "Ulaz:\\n8 2\\n1 1\\n2 2\\nIzlaz:\\n36",
    starter: "function solve(input) {\n  const d = input.trim().split(/\\s+/).map(Number);\n  const n = d[0], m = d[1];\n  // Broj slobodnih vrsta * broj slobodnih kolona\n  \n}",
    tests: [
      { inp: "8 2\n1 1\n2 2", out: "36" },
      { inp: "8 2\n1 1\n1 5", out: "42" },
      { inp: "4 3\n1 2\n2 2\n3 4", out: "2" },
      { inp: "10 1\n5 5", out: "81" }
    ]
  },
  {
    title: "5. Najkraci podniz sa zbirom >= S (dva_pokazivaca)",
    source: "Petlja Takprog - Post #29 (Tezi zadatak)",
    statement: "Dat je niz od N pozitivnih brojeva i ciljni zbir S (prvi red N i S, drugi red N brojeva). Nadji duzinu najkraceg uzastopnog podniza ciji je zbir bar S (ili 0 ako ne postoji).",
    sample: "Ulaz:\\n6 7\\n2 3 1 2 4 3\\nIzlaz:\\n2",
    starter: "function solve(input) {\n  const d = input.trim().split(/\\s+/).map(Number);\n  const n = d[0], s = d[1], a = d.slice(2);\n  // Tehnika dva pokazivaca\n  \n}",
    tests: [
      { inp: "6 7\n2 3 1 2 4 3", out: "2" },
      { inp: "5 11\n1 1 1 1 1", out: "0" },
      { inp: "5 15\n5 1 3 5 10", out: "2" },
      { inp: "4 8\n2 3 4 1", out: "3" }
    ]
  }
];

let currentTask = null;

function pickRandomTask() {
  currentTask = TASKS[Math.floor(Math.random() * TASKS.length)];
  document.getElementById('taskSource').textContent = currentTask.source;
  document.getElementById('taskTitle').textContent = currentTask.title;
  document.getElementById('taskStatement').textContent = currentTask.statement;
  document.getElementById('taskSample').textContent = currentTask.sample;
  document.getElementById('codeEditor').value = currentTask.starter;
  document.getElementById('verdict').textContent = "Ready. Pass all 4/4 test cases to unlock.";
}

function gradeSolution() {
  const code = document.getElementById('codeEditor').value;
  const verdictEl = document.getElementById('verdict');
  let log = "";
  let passed = 0;

  try {
    const userFn = new Function(code + "\nreturn solve;")();
    for (let i = 0; i < currentTask.tests.length; i++) {
      const t = currentTask.tests[i];
      const actual = String(userFn(t.inp)).trim();
      if (actual === t.out) {
        passed++;
        log += "[OK] Test #" + (i + 1) + ": Passed (" + actual + ")\\n";
      } else {
        log += "[WA] Test #" + (i + 1) + ": Expected " + t.out + ", got " + actual + "\\n";
      }
    }
    if (passed === currentTask.tests.length) {
      log += "\\nALL 4/4 TESTS PASSED! Unlocking for 2 minutes...";
      verdictEl.style.color = "#3fb950";
      verdictEl.textContent = log;
      setTimeout(() => {
        if (window.AndroidBridge) window.AndroidBridge.unlockAndStartCooldown();
      }, 600);
    } else {
      verdictEl.style.color = "#f85149";
      verdictEl.textContent = log;
    }
  } catch (err) {
    verdictEl.style.color = "#f85149";
    verdictEl.textContent = "Runtime / Syntax Error:\\n" + err.message;
  }
}

pickRandomTask();
</script>
</body>
</html>
"""
}
