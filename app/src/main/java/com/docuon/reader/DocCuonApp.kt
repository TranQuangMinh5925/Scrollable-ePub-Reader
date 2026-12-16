package com.docuon.reader

import android.app.Application
import com.docuon.reader.data.BookImporter
import com.docuon.reader.data.LibraryStore
import com.docuon.reader.data.SettingsStore
import java.io.File

class DocCuonApp : Application() {
    val libraryStore: LibraryStore by lazy {
        LibraryStore(File(filesDir, "library.json"))
    }
    val settingsStore: SettingsStore by lazy {
        SettingsStore(this)
    }
    val bookImporter: BookImporter by lazy {
        BookImporter(this, libraryStore)
    }
}
