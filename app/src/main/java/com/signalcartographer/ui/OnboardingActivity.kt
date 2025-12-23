package com.signalcartographer.ui

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.signalcartographer.MainActivity
import com.signalcartographer.R

class OnboardingActivity : AppCompatActivity() {

    private lateinit var viewPager: ViewPager2

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_onboarding)

        viewPager = findViewById(R.id.viewPager)
        val btnNext = findViewById<Button>(R.id.btnNext)

        val pages = listOf(
            OnboardingPage("Добро пожаловать", "Signal Cartographer поможет вам увидеть невидимые Wi-Fi волны вокруг вас.", R.drawable.ic_launcher_foreground),
            OnboardingPage("Сканирование", "Просто перемещайтесь по комнате. Приложение автоматически замеряет уровень сигнала в каждой точке.", R.drawable.ic_launcher_foreground),
            OnboardingPage("Тепловая карта", "Нажмите 'Generate Map', и искусственный интеллект (Gaussian Process) построит полную карту покрытия.", R.drawable.ic_launcher_foreground)
        )

        viewPager.adapter = OnboardingAdapter(pages)

        btnNext.setOnClickListener {
            if (viewPager.currentItem < pages.size - 1) {
                viewPager.currentItem += 1
            } else {
                startActivity(Intent(this, MainActivity::class.java))
                finish()
            }
        }
    }

    data class OnboardingPage(val title: String, val description: String, val imageRes: Int)

    class OnboardingAdapter(private val pages: List<OnboardingPage>) : RecyclerView.Adapter<OnboardingAdapter.ViewHolder>() {
        class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val title: TextView = view.findViewById(R.id.tvTitle)
            val desc: TextView = view.findViewById(R.id.tvDescription)
            val image: ImageView = view.findViewById(R.id.ivImage)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_onboarding, parent, false)
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val page = pages[position]
            holder.title.text = page.title
            holder.desc.text = page.description
            holder.image.setImageResource(page.imageRes)
        }

        override fun getItemCount() = pages.size
    }
}

