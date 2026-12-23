package com.tiangong.film

import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.net.Uri
import android.graphics.Color
import android.widget.*
import android.text.InputType

class MainActivity : Activity() {
 private lateinit var url: EditText
 private lateinit var player: VideoView
 private lateinit var info: TextView
 private fun dp(n:Int)=(n*resources.displayMetrics.density).toInt()
 private fun text(s:String,size:Float=16f)=TextView(this).apply{text=s;textSize=size;setTextColor(Color.DKGRAY);setPadding(4,dp(8),4,dp(8))}
 private fun btn(s:String, f:()->Unit)=Button(this).apply{text=s;setOnClickListener{f()}}
 override fun onCreate(savedInstanceState:Bundle?) { super.onCreate(savedInstanceState)
  val col=LinearLayout(this).apply{orientation=1;setPadding(dp(16),dp(16),dp(16),dp(12));setBackgroundColor(Color.rgb(247,249,252))}
  col.addView(text("天工影视",28f)); col.addView(text("正版影视发现 · 网络视频播放",14f))
  val search=EditText(this).apply{hint="搜索电影、电视剧或纪录片";singleLine=true}
  col.addView(search); col.addView(btn("搜索公开影视资料"){val q=search.text.toString().trim();if(q.isEmpty()) toast("请输入片名") else {val u=Uri.parse("https://archive.org/advancedsearch.php").buildUpon().appendQueryParameter("q","title:($q) AND mediatype:(movies)").appendQueryParameter("fl[]","identifier,title").appendQueryParameter("rows","25").appendQueryParameter("output","json").build();startActivity(Intent(Intent.ACTION_VIEW,u))}})
  col.addView(text("播放网络视频",19f));url=EditText(this).apply{hint="粘贴有权播放的 HTTPS MP4 视频地址";inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI};col.addView(url)
  col.addView(btn("播放"){play()});player=VideoView(this);col.addView(player,LinearLayout.LayoutParams(-1,dp(220)))
  col.addView(btn("暂停 / 继续"){if(player.isPlaying)player.pause() else player.start()});info=text("仅播放你拥有或获准访问的视频内容。",13f);col.addView(info)
  setContentView(ScrollView(this).apply{addView(col)})
 }
 private fun play(){val u=runCatching{Uri.parse(url.text.toString().trim())}.getOrNull();if(u==null||u.scheme!="https"||u.host.isNullOrBlank()){toast("请输入有效的 HTTPS 视频地址");return};player.setVideoURI(u);player.setOnPreparedListener{it.isLooping=false;player.start();info.text="正在播放"};player.setOnErrorListener{_,_,_->info.text="播放失败：地址可能不支持直接播放";true};info.text="正在加载…"}
 private fun toast(s:String)=Toast.makeText(this,s,Toast.LENGTH_SHORT).show()
}
