package com.example.pdfreader

import android.app.Application
import com.example.pdfreader.di.AppContainer
import com.example.pdfreader.utils.AppLogger
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader

class PdfReaderApplication : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        try {
            PDFBoxResourceLoader.init(applicationContext)
        } catch (e: Throwable) {
            AppLogger.e("PdfReaderApp", "PDFBoxResourceLoader init failed", e)
        }
        container = AppContainer(applicationContext)
    }
}
