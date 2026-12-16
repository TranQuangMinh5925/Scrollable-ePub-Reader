package com.docuon.reader

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import com.docuon.reader.ui.AppViewModel
import com.docuon.reader.ui.library.LibraryScreen
import com.docuon.reader.ui.reader.ReaderScreen
import com.docuon.reader.ui.theme.DocCuonTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            DocCuonTheme {
                val appViewModel: AppViewModel = viewModel()
                var openBookId by rememberSaveable { mutableStateOf<String?>(null) }

                val bookId = openBookId
                if (bookId == null) {
                    LibraryScreen(
                        viewModel = appViewModel,
                        onOpenBook = { id ->
                            appViewModel.clearReader()
                            openBookId = id
                        },
                    )
                } else {
                    ReaderScreen(
                        bookId = bookId,
                        viewModelStoreOwner = appViewModel.readerViewModelStoreOwner,
                        onBack = {
                            appViewModel.clearReader()
                            openBookId = null
                        },
                    )
                }
            }
        }
    }
}
