package com.example.vela;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.webkit.WebView;

import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

final class PageInspector {
    interface OnCloseListener {
        void onClose();
    }

    private static final int BACKGROUND = Color.rgb(11, 20, 40);
    private static final int SURFACE = Color.rgb(20, 32, 54);
    private static final int ACCENT = Color.rgb(66, 230, 196);
    private static final int TEXT = Color.rgb(245, 248, 255);
    private static final int MUTED = Color.rgb(166, 179, 202);
    private static final long PICK_TIMEOUT_MS = 45_000L;
    private static final String START_PICK_SCRIPT =
            "(function(){"
                    + "if(window.__valeSelectedElement&&window.__valeSavedOutline!==undefined)"
                    + "window.__valeSelectedElement.style.outline=window.__valeSavedOutline;"
                    + "window.__valePickHandler=function(e){"
                    + "var n=e.target;if(!n||n===document.documentElement)return;"
                    + "e.preventDefault();e.stopPropagation();e.stopImmediatePropagation();"
                    + "if(window.__valeSelectedElement&&window.__valeSavedOutline!==undefined)"
                    + "window.__valeSelectedElement.style.outline=window.__valeSavedOutline;"
                    + "window.__valeSelectedElement=n;window.__valeSavedOutline=n.style.outline;"
                    + "n.style.outline='2px solid #42e6c4';"
                    + "var p=[],x=n;while(x&&x.nodeType===1&&p.length<5){"
                    + "var s=x.tagName.toLowerCase();if(x.id){s+='#'+x.id;p.unshift(s);break;}"
                    + "if(x.classList.length)s+='.'+Array.from(x.classList).slice(0,2).join('.');"
                    + "p.unshift(s);x=x.parentElement;}"
                    + "var c=getComputedStyle(n),r=n.getBoundingClientRect(),a=[];"
                    + "var hidden=/^(?:value|checked|selected)$|^on|token|secret|pass|cookie|session|auth|credential|(?:^|[-_])key(?:$|[-_])/i;"
                    + "for(var i=0;i<n.attributes.length&&a.length<12;i++){"
                    + "var at=n.attributes[i],nm=at.name.toLowerCase();"
                    + "if(hidden.test(nm)||nm==='style')continue;"
                    + "var av=at.value;if(nm==='href'||nm==='src'){"
                    + "try{var u=new URL(av,document.baseURI);av=u.origin+u.pathname;}"
                    + "catch(ignore){av=av.split(/[?#]/)[0];}}"
                    + "a.push(nm+'=\"'+av.slice(0,100)+'\"');}"
                    + "window.__valeSelection={tag:n.tagName.toLowerCase(),id:(n.id||'').slice(0,120),"
                    + "classes:(n.className&&typeof n.className==='string'?n.className.slice(0,200):''),"
                    + "selector:p.join(' > ').slice(0,320),text:(n.innerText||n.textContent||'').trim().slice(0,180),"
                    + "attributes:a.join('\\n'),display:c.display,position:c.position,"
                    + "color:c.color,backgroundColor:c.backgroundColor,fontSize:c.fontSize,"
                    + "fontWeight:c.fontWeight,width:Math.round(r.width),height:Math.round(r.height),"
                    + "margin:c.margin,padding:c.padding,border:c.border};"
                    + "document.removeEventListener('click',window.__valePickHandler,true);"
                    + "};document.addEventListener('click',window.__valePickHandler,true);"
                    + "return true;})()";
    private static final String STOP_PICK_SCRIPT =
            "(function(){if(window.__valePickHandler)"
                    + "document.removeEventListener('click',window.__valePickHandler,true);"
                    + "if(window.__valeSelectedElement&&window.__valeSavedOutline!==undefined)"
                    + "window.__valeSelectedElement.style.outline=window.__valeSavedOutline;"
                    + "window.__valeSelectedElement=null;window.__valeSavedOutline=undefined;"
                    + "window.__valeSelection=null;return true;})()";
    private static final String GET_SELECTION_SCRIPT =
            "(function(){return JSON.stringify(window.__valeSelection||null);})()";

    private final Activity activity;
    private final WebView webView;
    private final FrameLayout pageContainer;
    private final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final OnCloseListener closeListener;
    private Dialog dialog;
    private LinearLayout pickerBanner;
    private TextView selectionDetails;
    private TextView consoleOutput;
    private EditText cssProperty;
    private EditText cssValue;
    private EditText consoleInput;
    private long pickerDeadline;
    private boolean picking;
    private boolean disposed;

    PageInspector(Activity activity, WebView webView, FrameLayout pageContainer, OnCloseListener closeListener) {
        this.activity = activity;
        this.webView = webView;
        this.pageContainer = pageContainer;
        this.closeListener = closeListener;
    }

    void show() {
        if (disposed || activity.isFinishing()) return;
        buildPanel();
    }

    void onNavigationStarted() {
        dispose();
    }

    boolean owns(WebView page) {
        return webView == page;
    }

    void dispose() {
        if (disposed) return;
        disposed = true;
        picking = false;
        handler.removeCallbacks(pollSelection);
        webView.evaluateJavascript(STOP_PICK_SCRIPT, null);
        removePickerBanner();
        if (dialog != null && dialog.isShowing()) dialog.dismiss();
        if (closeListener != null) closeListener.onClose();
    }

    private void buildPanel() {
        Dialog panel = new Dialog(activity);
        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(18), dp(16), dp(18), dp(12));
        content.setBackground(rounded(BACKGROUND, dp(24)));

        LinearLayout header = new LinearLayout(activity);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text("PAGE INSPECTOR", ACCENT, 14, true);
        title.setLetterSpacing(0.08f);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView close = text("×", MUTED, 26, false);
        close.setGravity(Gravity.CENTER);
        close.setContentDescription("Close page inspector");
        close.setOnClickListener(view -> panel.dismiss());
        header.addView(close, new LinearLayout.LayoutParams(dp(40), dp(40)));
        content.addView(header);

        TextView hint = text("Select an element to inspect its DOM details and edit page styles.", MUTED, 13, false);
        hint.setPadding(0, dp(2), 0, dp(10));
        content.addView(hint);

        ScrollView scroll = new ScrollView(activity);
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, 0, 0, dp(8));
        scroll.addView(body);

        TextView pick = actionButton("Select element on page", true);
        pick.setOnClickListener(view -> beginPicking(panel));
        body.addView(pick, matchWrap(dp(48), dp(8)));

        selectionDetails = text("No element selected yet.", TEXT, 13, false);
        selectionDetails.setPadding(dp(12), dp(12), dp(12), dp(12));
        selectionDetails.setBackground(rounded(SURFACE, dp(14)));
        selectionDetails.setTextIsSelectable(true);
        body.addView(selectionDetails, matchWrap(-2, dp(10)));

        body.addView(sectionLabel("LIVE CSS"));
        cssProperty = input("CSS property (for example: color)", false);
        body.addView(cssProperty, matchWrap(dp(48), dp(6)));
        cssValue = input("Value (for example: #42e6c4)", false);
        body.addView(cssValue, matchWrap(dp(48), dp(6)));
        TextView apply = actionButton("Apply CSS", true);
        apply.setContentDescription("Apply CSS property to selected element");
        apply.setOnClickListener(view -> applyStyle());
        TextView reset = actionButton("Reset", false);
        reset.setContentDescription("Reset CSS property on selected element");
        reset.setOnClickListener(view -> resetStyle());
        LinearLayout cssActions = new LinearLayout(activity);
        cssActions.setOrientation(LinearLayout.HORIZONTAL);
        cssActions.addView(apply, new LinearLayout.LayoutParams(0, dp(48), 1f));
        LinearLayout.LayoutParams resetParams = new LinearLayout.LayoutParams(0, dp(48), 1f);
        resetParams.leftMargin = dp(7);
        cssActions.addView(reset, resetParams);
        body.addView(cssActions, matchWrap(dp(48), dp(12)));

        body.addView(sectionLabel("PAGE CONSOLE"));
        TextView consoleHint = text("Expression results only; runs in this page's JavaScript context. console.log output is not captured.", MUTED, 12, false);
        consoleHint.setPadding(0, 0, 0, dp(7));
        body.addView(consoleHint);
        consoleInput = input("JavaScript expression", true);
        body.addView(consoleInput, matchWrap(dp(76), dp(6)));
        TextView run = actionButton("Run expression", false);
        run.setOnClickListener(view -> runExpression());
        body.addView(run, matchWrap(dp(44), dp(8)));
        consoleOutput = text("Output appears here and is not saved.", MUTED, 12, false);
        consoleOutput.setPadding(dp(10), dp(8), dp(10), dp(8));
        consoleOutput.setBackground(rounded(SURFACE, dp(12)));
        body.addView(consoleOutput, matchWrap(-2, dp(6)));

        TextView limitations = text(
                "Changes are temporary for this page. Inspection is limited to the main frame; this is not full Chrome DevTools or a network monitor.",
                MUTED, 11, false);
        limitations.setPadding(0, dp(4), 0, dp(4));
        body.addView(limitations);
        content.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        panel.setContentView(content);
        panel.setCanceledOnTouchOutside(false);
        panel.setOnDismissListener(ignored -> {
            if (!picking && !disposed) dispose();
        });
        dialog = panel;
        panel.show();
        Window window = panel.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setDimAmount(0.58f);
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            int screenHeight = activity.getResources().getDisplayMetrics().heightPixels;
            window.setLayout(-1, Math.min(dp(650), screenHeight - dp(48)));
            window.setGravity(Gravity.BOTTOM);
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        refreshSelection();
    }

    private void beginPicking(Dialog panel) {
        picking = true;
        pickerDeadline = android.os.SystemClock.elapsedRealtime() + PICK_TIMEOUT_MS;
        installPickerBanner();
        panel.dismiss();
        webView.evaluateJavascript(START_PICK_SCRIPT, null);
        handler.removeCallbacks(pollSelection);
        handler.post(pollSelection);
    }

    private final Runnable pollSelection = new Runnable() {
        @Override
        public void run() {
            if (!picking || disposed) return;
            if (android.os.SystemClock.elapsedRealtime() >= pickerDeadline) {
                cancelPicking(true);
                return;
            }
            webView.evaluateJavascript(GET_SELECTION_SCRIPT, result -> {
                if (!picking || disposed) return;
                JSONObject selection = decodeSelection(result);
                if (selection != null) {
                    picking = false;
                    removePickerBanner();
                    show();
                    updateSelection(selection);
                } else {
                    handler.postDelayed(this, 250);
                }
            });
        }
    };

    private void installPickerBanner() {
        removePickerBanner();
        pickerBanner = new LinearLayout(activity);
        pickerBanner.setGravity(Gravity.CENTER_VERTICAL);
        pickerBanner.setPadding(dp(14), dp(6), dp(8), dp(6));
        pickerBanner.setBackground(rounded(SURFACE, dp(16)));
        TextView instruction = text("Tap an element to inspect it", TEXT, 13, false);
        pickerBanner.addView(instruction, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView cancel = text("CANCEL", ACCENT, 12, true);
        cancel.setGravity(Gravity.CENTER);
        cancel.setPadding(dp(10), dp(8), dp(10), dp(8));
        cancel.setOnClickListener(view -> cancelPicking(true));
        pickerBanner.addView(cancel);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(-1, dp(50), Gravity.TOP);
        params.setMargins(dp(10), dp(10), dp(10), 0);
        pageContainer.addView(pickerBanner, params);
    }

    private void removePickerBanner() {
        if (pickerBanner != null) {
            pageContainer.removeView(pickerBanner);
            pickerBanner = null;
        }
    }

    private void cancelPicking(boolean reopenPanel) {
        if (!picking) return;
        picking = false;
        handler.removeCallbacks(pollSelection);
        webView.evaluateJavascript(
                "(function(){if(window.__valePickHandler)"
                        + "document.removeEventListener('click',window.__valePickHandler,true);return true;})()",
                null);
        removePickerBanner();
        if (reopenPanel && !disposed) show();
    }

    private void refreshSelection() {
        webView.evaluateJavascript(GET_SELECTION_SCRIPT, result -> {
            if (disposed || selectionDetails == null) return;
            JSONObject selection = decodeSelection(result);
            if (selection != null) updateSelection(selection);
        });
    }

    private void updateSelection(JSONObject selection) {
        String tag = selection.optString("tag", "element");
        String selector = selection.optString("selector", tag);
        String text = selection.optString("text", "");
        String classes = selection.optString("classes", "");
        String details = "<" + tag + ">"
                + "\nSelector: " + selector
                + (selection.optString("id", "").isEmpty() ? "" : "\nID: " + selection.optString("id"))
                + (classes.isEmpty() ? "" : "\nClasses: " + classes)
                + (text.isEmpty() ? "" : "\nText: " + text)
                + "\nDisplay: " + selection.optString("display", "—")
                + " · " + selection.optString("position", "—")
                + "\nColor: " + selection.optString("color", "—")
                + "\nBackground: " + selection.optString("backgroundColor", "—")
                + "\nFont: " + selection.optString("fontSize", "—")
                + " · weight " + selection.optString("fontWeight", "—")
                + "\nBox: " + selection.optInt("width", 0) + " × " + selection.optInt("height", 0)
                + "\nMargin: " + selection.optString("margin", "—")
                + "\nPadding: " + selection.optString("padding", "—")
                + "\nBorder: " + selection.optString("border", "—")
                + "\nAttributes (form and sensitive values hidden):\n"
                + (selection.optString("attributes", "").isEmpty()
                ? "No public attributes" : selection.optString("attributes"));
        selectionDetails.setText(details);
    }

    private void applyStyle() {
        String property = cssProperty.getText().toString().trim();
        String value = cssValue.getText().toString().trim();
        if (!DevToolsPolicy.isSafeCssProperty(property) || !DevToolsPolicy.isSafeCssValue(value)) {
            consoleOutput.setText(activity.getString(R.string.inspector_invalid_css));
            return;
        }
        String script = "(function(){var e=window.__valeSelectedElement;"
                + "if(!e||!e.isConnected)return 'Select a current page element first';"
                + "e.style.setProperty(" + JSONObject.quote(property) + ","
                + JSONObject.quote(value) + ");return 'Applied: ' + "
                + JSONObject.quote(property + ": " + value) + ";})()";
        webView.evaluateJavascript(script, result -> {
            if (!disposed && consoleOutput != null) {
                consoleOutput.setText(decodeString(result));
                refreshSelection();
            }
        });
    }

    private void resetStyle() {
        String property = cssProperty.getText().toString().trim();
        if (!DevToolsPolicy.isSafeCssProperty(property)) {
            consoleOutput.setText(activity.getString(R.string.inspector_invalid_reset));
            return;
        }
        String script = "(function(){var e=window.__valeSelectedElement;"
                + "if(!e||!e.isConnected)return 'Select a current page element first';"
                + "e.style.removeProperty(" + JSONObject.quote(property) + ");"
                + "return 'Reset: ' + " + JSONObject.quote(property) + ";})()";
        webView.evaluateJavascript(script, result -> {
            if (!disposed && consoleOutput != null) {
                consoleOutput.setText(decodeString(result));
                refreshSelection();
            }
        });
    }

    private void runExpression() {
        String expression = consoleInput.getText().toString().trim();
        if (expression.isEmpty() || expression.length() > 2000) {
            consoleOutput.setText(activity.getString(R.string.inspector_invalid_expression));
            return;
        }
        String script = "(function(){try{var v=(function(){return ("
                + expression
                + ");})();var s=JSON.stringify(v);return (s===undefined?String(v):s).slice(0,1000);"
                + "}catch(e){return 'Error: '+String(e);}})()";
        webView.evaluateJavascript(script, result -> {
            if (disposed || consoleOutput == null) return;
            String output = decodeString(result);
            if (output.length() > 1000) output = output.substring(0, 1000) + "…";
            consoleOutput.setText(output);
        });
    }

    private JSONObject decodeSelection(String result) {
        String json = decodeString(result);
        if (json.isEmpty() || "null".equals(json)) return null;
        try {
            return new JSONObject(json);
        } catch (JSONException exception) {
            return null;
        }
    }

    private static String decodeString(String result) {
        if (result == null) return "";
        try {
            Object value = new JSONTokener(result).nextValue();
            return value instanceof String ? (String) value : String.valueOf(value);
        } catch (JSONException exception) {
            return result;
        }
    }

    private TextView sectionLabel(String label) {
        TextView view = text(label, ACCENT, 11, true);
        view.setLetterSpacing(0.08f);
        view.setPadding(0, dp(7), 0, dp(6));
        return view;
    }

    private EditText input(String hint, boolean multiline) {
        EditText field = new EditText(activity);
        field.setTextColor(TEXT);
        field.setHintTextColor(MUTED);
        field.setTextSize(14);
        field.setHint(hint);
        field.setPadding(dp(12), dp(8), dp(12), dp(8));
        field.setBackground(rounded(SURFACE, dp(12)));
        field.setInputType(multiline
                ? InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setSingleLine(!multiline);
        if (multiline) field.setGravity(Gravity.TOP | Gravity.START);
        return field;
    }

    private TextView actionButton(String label, boolean primary) {
        TextView button = text(label, primary ? BACKGROUND : TEXT, 14, true);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(12), dp(8), dp(12), dp(8));
        button.setBackground(rounded(primary ? ACCENT : SURFACE, dp(14)));
        button.setFocusable(true);
        return button;
    }

    private TextView text(String value, int color, int size, boolean bold) {
        TextView view = new TextView(activity);
        view.setText(value);
        view.setTextColor(color);
        view.setTextSize(size);
        if (bold) view.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
        return view;
    }

    private LinearLayout.LayoutParams matchWrap(int height, int bottomMargin) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, height);
        params.bottomMargin = bottomMargin;
        return params;
    }

    private android.graphics.drawable.GradientDrawable rounded(int color, int radius) {
        android.graphics.drawable.GradientDrawable drawable = new android.graphics.drawable.GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);
        return drawable;
    }

    private int dp(float value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
}
