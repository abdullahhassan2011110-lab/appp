package com.example.flashexperience

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {

    private lateinit var cameraManager: CameraManager
    private var cameraId: String? = null
    private var isTorchOn = false
    private lateinit var statusText: TextView
    private lateinit var toggleButton: Button

    companion object {
        private const val CAMERA_PERMISSION_REQUEST = 100
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        cameraManager = getSystemService(CAMERA_SERVICE) as CameraManager
        buildScreen()
        findFlashCamera()
        updateUi()

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.CAMERA),
                CAMERA_PERMISSION_REQUEST
            )
        }
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(28, 32, 28, 32)
            setBackgroundColor(Color.rgb(18, 24, 38))
        }

        val title = TextView(this).apply {
            text = "كشاف الهاتف"
            textSize = 30f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }

        statusText = TextView(this).apply {
            textSize = 18f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
            setPadding(0, 24, 0, 36)
        }

        toggleButton = Button(this).apply {
            textSize = 22f
            isAllCaps = false
            minHeight = 64
            setOnClickListener { toggleTorch() }
        }

        val hint = TextView(this).apply {
            text = "اضغط الزر لتشغيل الفلاش أو إطفائه"
            textSize = 14f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
            setPadding(0, 32, 0, 0)
        }

        root.addView(title, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        root.addView(statusText, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        root.addView(toggleButton, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        root.addView(hint, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        setContentView(root)
    }

    private fun findFlashCamera() {
        try {
            cameraId = cameraManager.cameraIdList.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        } catch (_: Exception) {
            cameraId = null
        }
    }

    private fun toggleTorch() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.CAMERA),
                CAMERA_PERMISSION_REQUEST
            )
            return
        }

        val id = cameraId
        if (id == null) {
            Toast.makeText(this, "هذا الهاتف لا يحتوي على فلاش متاح", Toast.LENGTH_LONG).show()
            return
        }

        try {
            isTorchOn = !isTorchOn
            cameraManager.setTorchMode(id, isTorchOn)
            updateUi()
        } catch (_: Exception) {
            isTorchOn = false
            updateUi()
            Toast.makeText(this, "تعذر تشغيل الفلاش على هذا الجهاز", Toast.LENGTH_LONG).show()
        }
    }

    private fun updateUi() {
        if (!::statusText.isInitialized || !::toggleButton.isInitialized) return

        statusText.text = when {
            cameraId == null -> "لا يوجد فلاش متاح على هذا الجهاز"
            isTorchOn -> "الفلاش يعمل الآن"
            else -> "الفلاش متوقف"
        }

        toggleButton.text = if (isTorchOn) "إطفاء الفلاش" else "تشغيل الفلاش"
        toggleButton.setBackgroundColor(
            if (isTorchOn) Color.rgb(190, 65, 65) else Color.rgb(35, 155, 105)
        )
        toggleButton.setTextColor(Color.WHITE)
        toggleButton.isEnabled = cameraId != null
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == CAMERA_PERMISSION_REQUEST) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                findFlashCamera()
                updateUi()
            } else {
                statusText.text = "يحتاج التطبيق إلى إذن الكاميرا للتحكم في الفلاش"
                toggleButton.isEnabled = false
            }
        }
    }

    override fun onPause() {
        super.onPause()
        if (isTorchOn && cameraId != null) {
            try {
                cameraManager.setTorchMode(cameraId!!, false)
            } catch (_: Exception) {
            }
            isTorchOn = false
            updateUi()
        }
    }
}
