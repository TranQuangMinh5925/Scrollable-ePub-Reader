# JavaScript bridge used by the reader WebView
-keepclassmembers class com.docuon.reader.ui.reader.ReaderJsBridge {
    @android.webkit.JavascriptInterface <methods>;
}
