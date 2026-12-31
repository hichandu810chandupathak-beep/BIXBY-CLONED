package com.sam.assistant
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.widget.Button
import android.widget.EditText
import androidx.activity.ComponentActivity
class WelcomeActivity : ComponentActivity() {
 override fun attachBaseContext(base: android.content.Context){super.attachBaseContext(Look.wrap(base))}
 override fun onCreate(savedInstanceState: Bundle?) {
  super.onCreate(savedInstanceState)
  val prefs=getSharedPreferences("sam_setup",MODE_PRIVATE)
  val preview=intent.getBooleanExtra(EXTRA_PREVIEW,false)
  if(!preview&&prefs.getBoolean("welcome_complete",false)){openHome();return}
  setContentView(R.layout.activity_welcome)
  window.statusBarColor=getColor(R.color.home_bar)
  window.navigationBarColor=getColor(R.color.home_bar)
  animateIn()
  findViewById<Button>(R.id.getStartedButton).setOnClickListener {
   if(preview){finish();return@setOnClickListener}
   val phone=findViewById<EditText>(R.id.phoneNumberInput).text.toString().trim()
   prefs.edit().putBoolean("welcome_complete",true).putBoolean("greeting_pending",true)
    .putString("local_phone_number",phone).apply()
   openHome()
  }
 }
 private fun openHome(){startActivity(Intent(this,MainActivity::class.java));finish()}
 /** The icon pops in first, then each block slides up in turn. */
 private fun animateIn(){
  val icon=findViewById<View>(R.id.welcomeIcon)
  icon.scaleX=0.2f;icon.scaleY=0.2f;icon.alpha=0f;icon.rotation=-90f
  icon.animate().scaleX(1f).scaleY(1f).alpha(1f).rotation(0f).setDuration(900L).setInterpolator(OvershootInterpolator()).start()
  val content=findViewById<ViewGroup>(R.id.welcomeContent)
  for(i in 1 until content.childCount){
   val child=content.getChildAt(i)
   child.alpha=0f;child.translationY=60f
   child.animate().alpha(1f).translationY(0f).setStartDelay(600L+i*130L).setDuration(450L).start()
  }
 }
 companion object{const val EXTRA_PREVIEW="preview"}
}