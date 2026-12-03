package com.hexie.sf3forge;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.util.Base64;
import android.webkit.*;
import android.widget.Toast;
import androidx.webkit.WebViewAssetLoader;
import java.io.OutputStream;

public class MainActivity extends Activity {
    static final String HOME = "https://appassets.androidplatform.net/assets/index.html";
    WebView web;
    ValueCallback<Uri[]> pending;

    /** Page-side hook: turns blob downloads (Build ROM, PNG, WAV, project files) into saves to Downloads. */
    static final String HOOK = "(function(){if(window.__forge)return;window.__forge=1;"
        + "async function send(a){const b=await (await fetch(a.href)).blob();Android.begin(a.download||'file.bin');"
        + "const S=3*512*1024;for(let o=0;o<b.size;o+=S){const d=await new Promise(r=>{const f=new FileReader();f.onload=()=>r(f.result);f.readAsDataURL(b.slice(o,o+S))});Android.chunk(d.split(',')[1])}Android.end()}"
        + "document.addEventListener('click',e=>{const a=e.target.closest&&e.target.closest('a[download]');if(a&&a.href.startsWith('blob:')){e.preventDefault();e.stopPropagation();send(a)}},true);"
        + "const oc=HTMLAnchorElement.prototype.click;HTMLAnchorElement.prototype.click=function(){if(this.download&&this.href.startsWith('blob:')){send(this);return}return oc.apply(this,arguments)}})();";

    /** Studio pages are desktop layouts: lay them out 1000 css px wide (fits the screen, pinch to zoom), drop animations and blur
     *  that make weak phones lag, make buttons easier to hit, and let canvases take touch drawing without scrolling the page. */
    static final String FIT = "(function(){if(!location.pathname.includes('/studio/'))return;"
        + "var m=document.querySelector('meta[name=viewport]');if(!m){m=document.createElement('meta');m.name='viewport';document.head.appendChild(m)}"
        + "m.content='width=1000,minimum-scale=0.25,maximum-scale=5,user-scalable=yes';"
        + "if(!document.getElementById('forge-css')){var c=document.createElement('style');c.id='forge-css';"
        + "c.textContent='*,*::before,*::after{transition:none!important;animation:none!important;backdrop-filter:none!important;-webkit-backdrop-filter:none!important;text-shadow:none!important}"
        + "button,.btn,[role=tab],[role=button],select,input{min-height:34px}canvas{touch-action:none}html,body{-webkit-tap-highlight-color:transparent;overscroll-behavior:none}';document.head.appendChild(c)}})();";

    OutputStream out; Uri outUri; String outName;

    class Bridge {
        @JavascriptInterface public void begin(String name) {
            try {
                ContentValues v = new ContentValues();
                v.put(MediaStore.Downloads.DISPLAY_NAME, name);
                v.put(MediaStore.Downloads.IS_PENDING, 1);
                outUri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                out = getContentResolver().openOutputStream(outUri); outName = name;
            } catch (Exception e) { toast("Could not save: " + e.getMessage()); out = null; }
        }
        @JavascriptInterface public void chunk(String b64) {
            try { if (out != null) out.write(Base64.decode(b64, Base64.DEFAULT)); } catch (Exception e) { toast("Save failed: " + e.getMessage()); }
        }
        @JavascriptInterface public void end() {
            try {
                if (out == null) return;
                out.close(); out = null;
                ContentValues v = new ContentValues(); v.put(MediaStore.Downloads.IS_PENDING, 0);
                getContentResolver().update(outUri, v, null, null);
                toast("Saved to Downloads: " + outName);
            } catch (Exception e) { toast("Save failed: " + e.getMessage()); }
        }
    }

    void toast(String s) { runOnUiThread(() -> Toast.makeText(this, s, Toast.LENGTH_LONG).show()); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        web = new WebView(this);
        web.setLayerType(android.view.View.LAYER_TYPE_HARDWARE, null);
        web.setOverScrollMode(android.view.View.OVER_SCROLL_NEVER);
        setContentView(web);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true); s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false); s.setTextZoom(100); s.setCacheMode(WebSettings.LOAD_DEFAULT); s.setAllowFileAccess(false);
        s.setUseWideViewPort(true); s.setLoadWithOverviewMode(true); s.setSupportZoom(true); s.setBuiltInZoomControls(true); s.setDisplayZoomControls(false);
        final WebViewAssetLoader loader = new WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this)).build();
        web.addJavascriptInterface(new Bridge(), "Android");
        web.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) { return loader.shouldInterceptRequest(r.getUrl()); }
            @Override public void onPageFinished(WebView v, String url) { v.evaluateJavascript(HOOK, null); v.evaluateJavascript(FIT, null); }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return !r.getUrl().getHost().equals("appassets.androidplatform.net"); }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (pending != null) pending.onReceiveValue(null);
                pending = cb;
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE); i.setType("*/*");
                i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, p.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE);
                try { startActivityForResult(i, 7); } catch (Exception e) { pending = null; return false; }
                return true;
            }
        });
        web.loadUrl(HOME);
    }

    @Override protected void onActivityResult(int req, int res, Intent d) {
        if (req != 7 || pending == null) { super.onActivityResult(req, res, d); return; }
        Uri[] r = null;
        if (res == RESULT_OK && d != null) {
            if (d.getClipData() != null) { int n = d.getClipData().getItemCount(); r = new Uri[n]; for (int i = 0; i < n; i++) r[i] = d.getClipData().getItemAt(i).getUri(); }
            else if (d.getData() != null) r = new Uri[]{d.getData()};
        }
        pending.onReceiveValue(r); pending = null;
    }

    @Override public void onBackPressed() { if (web.canGoBack()) web.goBack(); else super.onBackPressed(); }
}
