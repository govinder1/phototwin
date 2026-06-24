package com.govi.phototwin

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.animation.AlphaAnimation
import android.view.animation.Animation
import android.view.animation.ScaleAnimation
import androidx.appcompat.app.AppCompatActivity
import com.govi.phototwin.databinding.ActivitySplashBinding

class SplashActivity : AppCompatActivity() {
    private lateinit var binding: ActivitySplashBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySplashBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // 1. Initial State: Hidden
        binding.mainContent.alpha = 0f

        // 2. Fade In Animation
        val fadeIn = AlphaAnimation(0f, 1f).apply {
            duration = 800
            fillAfter = true
            setAnimationListener(object : Animation.AnimationListener {
                override fun onAnimationStart(animation: Animation?) {}
                override fun onAnimationEnd(animation: Animation?) {
                    binding.mainContent.alpha = 1f
                    startPulseAnimation()
                }
                override fun onAnimationRepeat(animation: Animation?) {}
            })
        }
        binding.mainContent.startAnimation(fadeIn)

        // 3. Setup Button
        binding.btnGetStarted.setOnClickListener {
            navigateToMain()
        }
    }

    private fun startPulseAnimation() {
        val pulse = ScaleAnimation(
            1f, 1.05f, 
            1f, 1.05f,
            Animation.RELATIVE_TO_SELF, 0.5f,
            Animation.RELATIVE_TO_SELF, 0.5f
        ).apply {
            duration = 1000
            repeatMode = Animation.REVERSE
            repeatCount = Animation.INFINITE
        }
        binding.ivLogo.startAnimation(pulse)
    }

    private fun navigateToMain() {
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }
}
