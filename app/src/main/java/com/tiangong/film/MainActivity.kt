package com.tiangong.film

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.content.Intent
import android.net.Uri
import android.graphics.Color
import android.view.View
import android.content.pm.ActivityInfo
import android.view.ViewGroup
import android.widget.*
import android.text.InputType
import org.json.JSONObject
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

class MainActivity : Activity() {
 private lateinit var url: EditText
 private lateinit var player: VideoView
 private lateinit var info: TextView
 private lateinit var results: LinearLayout
 private lateinit var mainScroll: ScrollView
 private var fullscreen=false
 private lateinit var search: EditText
 private lateinit var scroll: ScrollView
 private var requestId=0
 private var searchRequestId=0
 private var archiveSearchOffset=0
 private var lastSearchQuery=""
 private var lastSortMode=0
 private val prefs by lazy { getSharedPreferences("film_history", MODE_PRIVATE) }
 private val pickVideo = 4102
 private fun dp(n:Int)=(n*resources.displayMetrics.density).toInt()
 private fun text(s:String,size:Float=16f)=TextView(this).apply{text=s;textSize=size;setTextColor(Color.DKGRAY);setPadding(4,dp(8),4,dp(8))}
 private fun btn(s:String, f:()->Unit)=Button(this).apply{text=s;setOnClickListener{f()}}
 override fun onCreate(savedInstanceState:Bundle?) { super.onCreate(savedInstanceState)
  val col=LinearLayout(this).apply{orientation=1;setPadding(dp(16),dp(16),dp(16),dp(12));setBackgroundColor(Color.rgb(247,249,252))}
  col.addView(text("天工影视 "+packageManager.getPackageInfo(packageName,0).versionName,28f)); col.addView(text("18+ 成人真人影视搜索 · 不含动画",14f))
  search=EditText(this).apply{hint="搜索18+真人影片关键词";maxLines=1}
  col.addView(search)
  val sortSpinner=Spinner(this)
  sortSpinner.adapter=ArrayAdapter(this,android.R.layout.simple_spinner_dropdown_item,listOf("相关度排序","下载量优先","最近添加"))
  col.addView(sortSpinner)
  col.addView(btn("搜索18+成人影视"){searchPublicFilms(sortSpinner.selectedItemPosition)})
  col.addView(btn("加载更多影视结果"){loadMoreArchiveResults()})
  col.addView(btn("我的收藏"){showFavorites()})
  col.addView(text("搜索结果",19f))
  results=LinearLayout(this).apply{orientation=1}
  col.addView(results)
  col.addView(text("播放网络视频",19f))
  url=EditText(this).apply{hint="粘贴你有权播放的 HTTPS MP4 / HLS 地址";inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI}
  col.addView(url); col.addView(btn("播放网络视频"){playUrl(url.text.toString())})
  col.addView(btn("选择手机本地视频"){val i=Intent(Intent.ACTION_OPEN_DOCUMENT).apply{addCategory(Intent.CATEGORY_OPENABLE);type="video/*"};startActivityForResult(i,pickVideo)})
  player=VideoView(this);col.addView(player,LinearLayout.LayoutParams(-1,dp(220)))
  player.setMediaController(MediaController(this).apply{setAnchorView(player)})
  col.addView(btn("全屏 / 退出全屏"){toggleFullscreen()})
  col.addView(btn("暂停 / 继续"){if(player.isPlaying)player.pause() else player.start()})
  col.addView(btn("播放历史"){showHistory()})
  info=text("仅显示可核实18+分级的真人影视资料；不显示动画或未评级内容。播放仅限合法授权资源。",13f);col.addView(info)
  scroll=ScrollView(this).apply{addView(col)};setContentView(scroll)
  if(!prefs.getBoolean("adult_gate_confirmed",false)) showAdultGate()
 }
 private fun showAdultGate(){
  AlertDialog.Builder(this).setTitle("18+ 成人内容提示")
   .setMessage("本应用搜索范围仅限具有明确18+分级依据的成人真人影视资料。请确认你已年满18岁，并遵守所在地法律及内容平台规则。")
   .setCancelable(false)
   .setPositiveButton("我已年满18岁"){_,_->prefs.edit().putBoolean("adult_gate_confirmed",true).apply()}
   .setNegativeButton("未满18岁，退出"){_,_->finish()}.show()
 }
 private fun searchPublicFilms(sortMode:Int=0){
  val q=search.text.toString().trim()
  if(q.isEmpty()){toast("请输入关键词");return}
  results.removeAllViews();results.addView(text("正在查询具有明确18+分级的真人影视目录…",14f))
  val token=++searchRequestId
  thread {
   try{
    val uri=Uri.parse("https://itunes.apple.com/search").buildUpon().appendQueryParameter("term",q).appendQueryParameter("entity","movie").appendQueryParameter("limit","100").build()
    val conn=(URL(uri.toString()).openConnection() as HttpURLConnection).apply{connectTimeout=12000;readTimeout=18000;requestMethod="GET";setRequestProperty("User-Agent","TiangongFilm/1.2")}
    val body=conn.inputStream.bufferedReader().use{it.readText()};conn.disconnect()
    val docs=JSONObject(body).optJSONArray("results") ?: JSONArray()
    val accepted=ArrayList<JSONObject>()
    val excluded=listOf("animation","anime","cartoon","children","kids","family")
    for(i in 0 until docs.length()){
     val item=docs.optJSONObject(i) ?: continue
     val rating=item.optString("contentAdvisoryRating").uppercase()
     val explicit=item.optString("trackExplicitness").equals("explicit",true)
     val genres=item.optJSONArray("genres");var isAnimation=false
     if(genres!=null)for(g in 0 until genres.length()){val genre=genres.optString(g).lowercase();if(excluded.any{genre.contains(it)})isAnimation=true}
     val verifiedAdult=explicit || rating in setOf("18+","18","NC-17","TV-MA")
     if(verifiedAdult && !isAnimation)accepted.add(item)
    }
    runOnUiThread{
     if(token!=searchRequestId)return@runOnUiThread
     results.removeAllViews()
     if(accepted.isEmpty()){results.addView(text("没有找到带有可核实18+分级的真人影视条目。当前目录不会把未评级影片猜测为成人内容。",14f));info.text="检索到 "+docs.length()+" 条目录记录，其中符合严格18+分级且非动画的结果为0条。";return@runOnUiThread}
     for(item in accepted){
      val title=item.optString("trackName","未命名影片");val preview=item.optString("previewUrl");val id=item.optString("trackId",title)
      val rating=item.optString("contentAdvisoryRating");val year=item.optString("releaseDate").take(4)
      val genre=item.optJSONArray("genres")?.let{a->(0 until a.length()).joinToString("、"){a.optString(it)}} ?: ""
      val line=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=android.view.Gravity.CENTER_VERTICAL}
      line.addView(btn("18+  "+title){if(preview.startsWith("https://"))playUrl(preview) else toast("已找到18+影片资料，但目录没有提供可直接播放的预告视频。")},LinearLayout.LayoutParams(0,dp(52),1f))
      line.addView(btn(if(isFavorite(id))"★" else "☆"){toggleFavorite(id,title)})
      results.addView(line);results.addView(text(listOf(rating,year,genre).filter{it.isNotBlank()}.joinToString(" · "),12f))
     }
     info.text="符合明确18+分级的真人影视 "+accepted.size+" 条；动画和未评级内容已排除。"
    }
   }catch(e:Exception){runOnUiThread{if(token==searchRequestId){results.removeAllViews();results.addView(text("成人影视目录暂时不可用，请稍后重试。"));info.text=e.localizedMessage ?: "网络错误"}}}
  }
 } private fun loadMoreArchiveResults(){
  if(lastSearchQuery.isBlank()){toast("请先搜索关键词");return}
  val q=lastSearchQuery;val sort=lastSortMode;val token=searchRequestId
  thread {
   try{
    val terms=q.replace("\\"," ").replace("\""," ").split(Regex("\\s+")).filter{it.isNotBlank()}.distinct().take(8)
    val clauses=terms.map{term->val t=term.replace("("," ").replace(")"," ").replace(":"," ").trim();"(title:$t OR description:$t OR subject:$t OR creator:$t)"}
    val query="mediatype:movies AND ("+clauses.joinToString(" OR ")+")"
    val uri=Uri.parse("https://archive.org/advancedsearch.php").buildUpon().appendQueryParameter("q",query).appendQueryParameter("fl[]","identifier").appendQueryParameter("fl[]","title").appendQueryParameter("fl[]","description").appendQueryParameter("fl[]","subject").appendQueryParameter("fl[]","creator").appendQueryParameter("fl[]","date").appendQueryParameter("rows","100").appendQueryParameter("start",archiveSearchOffset.toString()).appendQueryParameter("output","json").apply{if(sort==1)appendQueryParameter("sort[]","downloads desc")else if(sort==2)appendQueryParameter("sort[]","date desc")}.build()
    val conn=(URL(uri.toString()).openConnection() as HttpURLConnection).apply{connectTimeout=12000;readTimeout=15000}
    val body=conn.inputStream.bufferedReader().use{it.readText()};conn.disconnect()
    val response=JSONObject(body).getJSONObject("response");val docs=response.getJSONArray("docs");val total=response.optInt("numFound",docs.length())
    runOnUiThread{
     if(token!=searchRequestId)return@runOnUiThread
     for(i in 0 until docs.length()){
      val item=docs.getJSONObject(i);val id=item.optString("identifier");val title=item.optString("title",id)
      val line=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=android.view.Gravity.CENTER_VERTICAL}
      line.addView(btn("▶  "+title){loadAndPlayArchiveItem(id,title)},LinearLayout.LayoutParams(0,dp(52),1f))
      line.addView(btn(if(isFavorite(id))"★" else "☆"){toggleFavorite(id,title)})
      results.addView(line)
     }
     archiveSearchOffset += docs.length()
     info.text="新增 "+docs.length()+" 条；已加载 "+archiveSearchOffset+" / "+total
     if(docs.length()==0)toast("已经没有更多结果")
    }
   }catch(e:Exception){runOnUiThread{toast("加载更多失败，请稍后重试")}}
  }
 }
 private fun searchAdditionalCatalogs(keyword:String,token:Int){
  thread {
   try{
    val uri=Uri.parse("https://itunes.apple.com/search").buildUpon().appendQueryParameter("term",keyword).appendQueryParameter("entity","movie").appendQueryParameter("limit","30").build()
    val conn=(URL(uri.toString()).openConnection() as HttpURLConnection).apply{connectTimeout=12000;readTimeout=15000;setRequestProperty("User-Agent","TiangongFilm/1.0")}
    val body=conn.inputStream.bufferedReader().use{it.readText()};conn.disconnect()
    val items=JSONObject(body).optJSONArray("results") ?: JSONArray()
    runOnUiThread{
     if(token!=searchRequestId)return@runOnUiThread
     results.addView(text("Apple 影视目录 · "+items.length()+" 条",15f))
     for(i in 0 until items.length()){
      val item=items.optJSONObject(i) ?: continue
      val title=item.optString("trackName");if(title.isBlank())continue
      val preview=item.optString("previewUrl")
      val detail=listOf(item.optString("artistName"),item.optString("releaseDate").take(4),item.optString("primaryGenreName")).filter{it.isNotBlank()}.joinToString(" · ")
      results.addView(btn(if(preview.isNotBlank()) "▶ 预告片 · "+title else title){if(preview.isNotBlank())playUrl(preview) else toast("找到影片资料，但该条目没有预告片播放地址")})
      results.addView(text(detail,12f))
     }
    }
   }catch(e:Exception){runOnUiThread{if(token==searchRequestId)results.addView(text("Apple 影视目录暂时不可用。",12f))}}
  }
  thread {
   try{
    val uri=Uri.parse("https://api.tvmaze.com/search/shows").buildUpon().appendQueryParameter("q",keyword).build()
    val conn=(URL(uri.toString()).openConnection() as HttpURLConnection).apply{connectTimeout=12000;readTimeout=15000;setRequestProperty("User-Agent","TiangongFilm/1.0")}
    val body=conn.inputStream.bufferedReader().use{it.readText()};conn.disconnect()
    val items=JSONArray(body)
    runOnUiThread{
     if(token!=searchRequestId)return@runOnUiThread
     results.addView(text("TVMaze 剧集目录 · "+items.length()+" 条",15f))
     for(i in 0 until items.length()){
      val show=items.optJSONObject(i)?.optJSONObject("show") ?: continue
      val title=show.optString("name");if(title.isBlank())continue
      val detail=listOf(show.optString("premiered").take(4),show.optString("type"),show.optString("language")).filter{it.isNotBlank()}.joinToString(" · ")
      results.addView(btn("剧集资料 · "+title){toast(detail.ifBlank{"已找到剧集资料；该目录不提供视频流"})})
     }
    }
   }catch(e:Exception){runOnUiThread{if(token==searchRequestId)results.addView(text("剧集目录暂时不可用。",12f))}}
  }
 }
 private fun loadAndPlayArchiveItem(identifier:String,title:String){
  val token=++requestId
  info.text="正在查找可播放的视频文件…"
  player.post { scroll.smoothScrollTo(0,player.top) }
  thread {
   try {
    val endpoint=URL("https://archive.org/metadata/"+Uri.encode(identifier)+"/files")
    val conn=(endpoint.openConnection() as HttpURLConnection).apply{connectTimeout=12000;readTimeout=20000;setRequestProperty("User-Agent","TiangongFilm/1.0")}
    val body=conn.inputStream.bufferedReader().use{it.readText()};conn.disconnect()
    val files=JSONObject(body).optJSONArray("result") ?: JSONObject(body).optJSONArray("files")
    if(files==null) throw Exception("来源没有提供文件列表")
    var chosen:String?=null
    for(i in 0 until files.length()){
     val item=files.optJSONObject(i) ?: continue
     val name=item.optString("name")
     val format=item.optString("format").lowercase()
     val lower=name.lowercase()
     val privateFlag=item.optString("private")=="true"
     if(!privateFlag && (lower.endsWith(".mp4") || format.contains("mpeg4") || format.contains("h.264")) && !lower.contains("thumb") && !lower.endsWith(".torrent")){
      chosen=name; if(lower.endsWith(".mp4")) break
     }
    }
    if(chosen==null) throw Exception("没有找到可直接播放的 MP4 文件")
    val encoded=chosen.split("/").joinToString("/") { Uri.encode(it) }
    val stream=Uri.parse("https://archive.org/download/"+Uri.encode(identifier)+"/"+encoded)
    runOnUiThread { if(token==requestId){info.text="已找到视频：$title"; startPlayback(stream,title)} }
   } catch(e:Exception){runOnUiThread{info.text="无法直接播放：${e.localizedMessage ?: "来源不可用"}";toast("该条目没有可用的直播放文件")}}
  }
 }


 private fun favorites():MutableSet<String> = prefs.getStringSet("favorites", emptySet())?.toMutableSet() ?: mutableSetOf()
 private fun isFavorite(id:String)=favorites().any{it.substringBefore("|")==id}
 private fun toggleFavorite(id:String,title:String){
  val set=favorites(); val old=set.firstOrNull{it.substringBefore("|")==id}
  if(old!=null)set.remove(old) else set.add(id+"|"+title.replace("|"," "))
  prefs.edit().putStringSet("favorites",set).apply()
 }
 private fun showFavorites(){
  results.removeAllViews()
  val list=favorites()
  if(list.isEmpty()){results.addView(text("还没有收藏影片。搜索结果旁边的星标可以收藏。"));return}
  for(entry in list){
   val id=entry.substringBefore("|");val title=entry.substringAfter("|",id)
   val line=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=android.view.Gravity.CENTER_VERTICAL}
   line.addView(btn("▶  "+title){loadAndPlayArchiveItem(id,title)},LinearLayout.LayoutParams(0,dp(52),1f))
   line.addView(btn("取消收藏"){toggleFavorite(id,title);showFavorites()})
   results.addView(line)
  }
 }
 private fun toggleFullscreen(){
  if(!fullscreen){
   (player.parent as? ViewGroup)?.removeView(player)
   requestedOrientation=ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
   player.layoutParams=ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.MATCH_PARENT)
   setContentView(FrameLayout(this).apply{addView(player,FrameLayout.LayoutParams(-1,-1))})
   window.decorView.systemUiVisibility=View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
   fullscreen=true
  }else{exitFullscreen()}
 }
 private fun exitFullscreen(){
  if(!fullscreen)return
  (player.parent as? ViewGroup)?.removeView(player)
  requestedOrientation=ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
  player.layoutParams=LinearLayout.LayoutParams(-1,dp(220))
  mainScroll.post { 
   val root=mainScroll.getChildAt(0) as? LinearLayout
   if(root!=null){val index=root.indexOfChild(info);root.addView(player,index)}
   setContentView(mainScroll)
   window.decorView.systemUiVisibility=View.SYSTEM_UI_FLAG_VISIBLE
  }
  fullscreen=false
 }
 override fun onBackPressed(){if(fullscreen){exitFullscreen()}else{super.onBackPressed()}}


 private fun playUrl(raw:String){
  val u=runCatching{Uri.parse(raw.trim())}.getOrNull()
  if(u==null||u.scheme!="https"||u.host.isNullOrBlank()){toast("请输入有效的 HTTPS 视频地址");return}
  startPlayback(u)
 }
 private fun startPlayback(u:Uri,title:String=u.lastPathSegment ?: "视频"){
  player.setOnPreparedListener{it.isLooping=false;player.start();info.text="正在播放：${u.lastPathSegment ?: "视频"}"}
  player.setOnErrorListener{_,_,_->info.text="播放失败：此地址可能不是可直接播放的视频流";true}
  prefs.edit().putString("last_uri",u.toString()).apply()
  val history=try{JSONArray(prefs.getString("history_json","[]") ?: "[]")}catch(_:Exception){JSONArray()}
  val updated=JSONArray()
  updated.put(JSONObject().put("title",title).put("uri",u.toString()))
  for(i in 0 until history.length()){
   val old=history.optJSONObject(i) ?: continue
   if(old.optString("uri")!=u.toString() && updated.length()<20) updated.put(old)
  }
  prefs.edit().putString("history_json",updated.toString()).apply()
  info.text="正在加载视频…"
  player.setVideoURI(u)
  player.post { scroll.smoothScrollTo(0,player.top) }
 }
 @Deprecated("Deprecated in Android")
 override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?){super.onActivityResult(requestCode,resultCode,data);if(requestCode==pickVideo&&resultCode==RESULT_OK){data?.data?.let{uri->contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);startPlayback(uri)}}}
 private fun showHistory(){
  results.removeAllViews()
  val history=try{JSONArray(prefs.getString("history_json","[]") ?: "[]")}catch(_:Exception){JSONArray()}
  if(history.length()==0){results.addView(text("暂无播放历史"));return}
  for(i in 0 until history.length()){
   val item=history.optJSONObject(i) ?: continue
   val title=item.optString("title","视频");val uri=item.optString("uri")
   val line=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=android.view.Gravity.CENTER_VERTICAL}
   line.addView(btn("▶  "+title){playUrl(uri)},LinearLayout.LayoutParams(0,dp(52),1f))
   line.addView(btn("填入地址"){url.setText(uri)})
   results.addView(line)
  }
 }
 private fun toast(s:String)=Toast.makeText(this,s,Toast.LENGTH_SHORT).show()
}
