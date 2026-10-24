package com.emmy.spendingtracker

import android.app.Application
import android.content.Context
import com.emmy.spendingtracker.data.AppDatabase
import com.emmy.spendingtracker.data.Repository
import com.emmy.spendingtracker.util.Notifier

class SpendingApp : Application() {
    val db by lazy { AppDatabase.get(this) }
    val repo by lazy { Repository(db) }

    override fun onCreate() {
        super.onCreate()
        Notifier.createChannel(this)
    }
}

fun Context.app(): SpendingApp = applicationContext as SpendingApp
