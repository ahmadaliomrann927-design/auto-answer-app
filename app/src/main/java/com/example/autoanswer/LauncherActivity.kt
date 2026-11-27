package com.example.autoanswer

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast

class LauncherActivity : Activity() {

    private data class AppItem(val label: String, val packageName: String)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val apps = loadInstalledApps()

        val title = TextView(this).apply {
            text = "اختر التطبيق"
            textSize = 22f
            gravity = Gravity.CENTER
            setPadding(24, 48, 24, 24)
        }
        val accessButton = Button(this).apply {
            text = "تفعيل خدمة الوصول"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }
        val list = ListView(this).apply {
            adapter = ArrayAdapter(
                this@LauncherActivity,
                android.R.layout.simple_list_item_1,
                apps.map { it.label }
            )
            setOnItemClickListener { _, _, position, _ ->
                openApp(apps[position])
            }
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(title)
            addView(accessButton)
            addView(list)
        })
    }

    private fun loadInstalledApps(): List<AppItem> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return packageManager.queryIntentActivities(intent, 0)
            .map { AppItem(it.loadLabel(packageManager).toString(), it.activityInfo.packageName) }
            .filter { it.packageName != packageName }
            .sortedBy { it.label.lowercase() }
    }

    private fun openApp(app: AppItem) {
        getSharedPreferences("settings", MODE_PRIVATE)
            .edit().putString("target_package", app.packageName).apply()

        val launch = packageManager.getLaunchIntentForPackage(app.packageName)
        if (launch != null) {
            startActivity(launch)
        } else {
            Toast.makeText(this, "تعذر فتح التطبيق", Toast.LENGTH_SHORT).show()
        }
    }
}
