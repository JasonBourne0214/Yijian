package cn.yiju.xiangqi;

import android.app.Activity;
import android.content.SharedPreferences;
import android.webkit.*;
import android.widget.LinearLayout;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.IOException;

/** Web and in-app editions share the exact same bundled document. No network, files or navigation. */
final class DesignPage extends LinearLayout {
    private final WebView web;
    private volatile boolean closed;
    DesignPage(Activity activity,Match.Setup setup,Runnable close) throws IOException {
        super(activity);
        String html;
        try(InputStream in=activity.getAssets().open("index.html");
            ByteArrayOutputStream bytes=new ByteArrayOutputStream()){
            byte[] chunk=new byte[8192];int n;
            while((n=in.read(chunk))!=-1)bytes.write(chunk,0,n);
            html=bytes.toString("UTF-8");
        }
        UI ui=new UI(activity);
        setOrientation(VERTICAL);setBackgroundColor(UI.WHITE);
        LinearLayout nav=ui.row();ui.pad(nav,12,6);
        ui.flex(nav,ui.txt("界面设计  ·  "+setup.title,16,UI.INK,true));
        nav.addView(ui.button("返回首页",UI.PALE,UI.GREEN,close));addView(nav);
        web=new WebView(activity);
        WebSettings settings=web.getSettings();
        settings.setAllowFileAccess(false);settings.setAllowContentAccess(false);
        settings.setBlockNetworkLoads(true);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setJavaScriptEnabled(true);settings.setDomStorageEnabled(true);
        web.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest request){return true;}
        });
        SharedPreferences prefs=setup.prefs;
        web.addJavascriptInterface(new Object(){
            @JavascriptInterface public String title(){return setup.title;}
            @JavascriptInterface public boolean thinkFirst(){return setup.thinkFirst();}
            @JavascriptInterface public String load(){return ThemeCode.export(prefs);}
            @JavascriptInterface public boolean apply(String code){return !closed&&ThemeCode.apply(prefs,code);}
        },"Yijian");
        ui.flex(this,web);
        web.loadDataWithBaseURL("https://yijian.invalid/",html,"text/html","UTF-8",null);
    }
    @Override protected void onDetachedFromWindow(){
        closed=true;web.removeJavascriptInterface("Yijian");web.stopLoading();
        super.onDetachedFromWindow();
        removeView(web);web.destroy();
    }
}
