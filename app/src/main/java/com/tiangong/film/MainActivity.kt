package com.tiangong.film

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.content.Intent
import android.net.Uri
import android.graphics.Color
import android.graphics.BitmapFactory
import android.graphics.Bitmap
import android.view.View
import android.content.pm.ActivityInfo
import android.view.ViewGroup
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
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
 private lateinit var seekBar: SeekBar
 private lateinit var progressLabel: TextView
 private var userSeeking=false
 private val playbackSpeeds=floatArrayOf(1.0f,1.25f,1.5f,2.0f)
 private var playbackSpeedIndex=0
 private var activeMediaPlayer:android.media.MediaPlayer?=null
 private lateinit var speedButton:Button
 private lateinit var info: TextView
 private lateinit var retryButton: Button
 private var lastPlaybackTitle="视频"
 private lateinit var results: LinearLayout
 private lateinit var catalogFilterButton: Button
 private lateinit var catalogSortButton: Button
 private lateinit var catalogFilterSummary: TextView
 private var playlistFilter="all"
 private var playlistSort="default"
 private val selectedPlaylistUris=linkedSetOf<String>()
 private val automaticBackupInProgress=java.util.concurrent.atomic.AtomicBoolean(false)
 private lateinit var mainScroll: ScrollView
 private var fullscreen=false
 private var fullscreenControls:View?=null
 private val fullscreenControlsHide=object:Runnable{override fun run(){if(fullscreen && ::player.isInitialized && player.isPlaying)fullscreenControls?.visibility=View.GONE}}
 private fun scheduleFullscreenControlsHide(){playbackHandler.removeCallbacks(fullscreenControlsHide);if(fullscreen && ::player.isInitialized && player.isPlaying)playbackHandler.postDelayed(fullscreenControlsHide,4000)}
 private val playbackHandler=Handler(Looper.getMainLooper())
 private var activePlaybackUri=""
 private var pendingResumeMs=0
 private var resumeAfterBackground=false
 private lateinit var search: EditText
 private lateinit var yearFilter: EditText
 private lateinit var languageFilter: EditText
 private lateinit var countryFilter: EditText
 private lateinit var scroll: ScrollView
 private var requestId=0
 private var searchRequestId=0
 private var archiveSearchOffset=0
 private var lastSearchQuery=""
 private var lastSortMode=0
 private var tmdbPage=1
 private var tmdbTotalPages=1
 private var tmdbLoading=false
 private var tmdbQuery=""
 private var tmdbYear=""
 private var tmdbLanguage=""
 private var tmdbCountry=""
 private var tmdbSortMode=0
 private val posterCache=object:LinkedHashMap<String,Bitmap>(32,0.75f,true) { override fun removeEldestEntry(eldest:MutableMap.MutableEntry<String,Bitmap>?):Boolean = size>80 }
 private val posterPending=mutableSetOf<String>()
 private val movieDetailCache=object:LinkedHashMap<String,JSONObject>(24,0.75f,true){override fun removeEldestEntry(eldest:MutableMap.MutableEntry<String,JSONObject>?):Boolean=size>60}
 private val searchResponseCache=object:LinkedHashMap<String,Pair<Long,String>>(24,0.75f,true){override fun removeEldestEntry(eldest:MutableMap.MutableEntry<String,Pair<Long,String>>?):Boolean=size>30}
 private val prefs by lazy { getSharedPreferences("film_history", MODE_PRIVATE) }
 private val pickVideo = 4102
 private val pickPlaylist = 4103
 private val exportBackupRequest = 4104
 private val importBackupRequest = 4105
 private val exportPlaylistRequest = 4106
 private fun dp(n:Int)=(n*resources.displayMetrics.density).toInt()
 private fun text(s:String,size:Float=16f)=TextView(this).apply{text=s;textSize=size;setTextColor(Color.DKGRAY);setPadding(4,dp(8),4,dp(8))}
 private fun btn(s:String, f:()->Unit)=Button(this).apply{text=s;setOnClickListener{f()}}
 override fun onCreate(savedInstanceState:Bundle?) { super.onCreate(savedInstanceState)
  val col=LinearLayout(this).apply{orientation=1;setPadding(dp(16),dp(16),dp(16),dp(12));setBackgroundColor(Color.rgb(247,249,252))}
  col.addView(text("天工影视 "+packageManager.getPackageInfo(packageName,0).versionName,28f))
  search=EditText(this).apply{hint="搜索影视关键词";maxLines=1;imeOptions=EditorInfo.IME_ACTION_SEARCH}
  search.setOnEditorActionListener{_,action,_ -> if(action==EditorInfo.IME_ACTION_SEARCH){hideKeyboard();searchPublicFilms();true}else false}
  col.addView(search)
  yearFilter=EditText(this).apply{hint="年份筛选（例如 2024）";inputType=InputType.TYPE_CLASS_NUMBER;maxLines=1}
  languageFilter=EditText(this).apply{hint="语言代码（en / ja / ko / zh）";maxLines=1}
  countryFilter=EditText(this).apply{hint="国家/地区代码（US / JP / KR / GB）";maxLines=1}
  val catalogActions=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL}
  catalogFilterButton=btn("筛选条件"){showCatalogFilters()}
  catalogSortButton=btn("排序：热度"){showCatalogSortOptions()}
  catalogActions.addView(catalogFilterButton,LinearLayout.LayoutParams(0,dp(48),1f))
  catalogActions.addView(catalogSortButton,LinearLayout.LayoutParams(0,dp(48),1f))
  col.addView(catalogActions)
  catalogFilterSummary=text("未设置筛选条件",12f).apply{setTextColor(Color.GRAY)}
  col.addView(catalogFilterSummary)
  col.addView(btn("搜索影视资料"){hideKeyboard();searchPublicFilms()})
  col.addView(btn("搜索历史"){showSearchHistory()})
  col.addView(btn("更多结果"){loadMoreTmdbResults()})
  col.addView(btn("导出数据备份"){exportUserBackup()})
  col.addView(btn("导入数据备份"){importUserBackup()})
  col.addView(btn("恢复最近自动备份"){restoreAutomaticLocalBackup()})
  
  results=LinearLayout(this).apply{orientation=1}
  col.addView(results)
  
  url=EditText(this).apply{hint="视频地址";inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI}
  col.addView(url); col.addView(btn("播放网络视频"){playUrl(url.text.toString())})
  col.addView(btn("选择手机本地视频"){val i=Intent(Intent.ACTION_OPEN_DOCUMENT).apply{addCategory(Intent.CATEGORY_OPENABLE);type="video/*"};startActivityForResult(i,pickVideo)})
  col.addView(btn("导入授权播放列表（M3U）"){val i=Intent(Intent.ACTION_OPEN_DOCUMENT).apply{addCategory(Intent.CATEGORY_OPENABLE);type="*/*"};startActivityForResult(i,pickPlaylist)})
  col.addView(btn("打开已导入播放列表"){showPlaylist()})
  player=VideoView(this);col.addView(player,LinearLayout.LayoutParams(-1,dp(220)))
  player.setMediaController(MediaController(this).apply{setAnchorView(player)})
  progressLabel=text("00:00 / 00:00",12f);col.addView(progressLabel)
  seekBar=SeekBar(this).apply{max=1000;setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
   override fun onStartTrackingTouch(bar:SeekBar){userSeeking=true}
   override fun onStopTrackingTouch(bar:SeekBar){if(::player.isInitialized && player.duration>0)player.seekTo((player.duration.toLong()*bar.progress/1000L).toInt());userSeeking=false}
   override fun onProgressChanged(bar:SeekBar,value:Int,fromUser:Boolean){}
  })}
  col.addView(seekBar,LinearLayout.LayoutParams(-1,ViewGroup.LayoutParams.WRAP_CONTENT))
  val seekButtons=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL}
  seekButtons.addView(btn("⏪ 15秒"){seekBy(-15000)},LinearLayout.LayoutParams(0,dp(48),1f))
  seekButtons.addView(btn("⏩ 15秒"){seekBy(15000)},LinearLayout.LayoutParams(0,dp(48),1f))
  col.addView(seekButtons)
  col.addView(btn("全屏 / 退出全屏"){toggleFullscreen()})
  col.addView(btn("暂停 / 继续"){if(player.isPlaying)player.pause() else player.start()})
  speedButton=btn("速度 1.0×"){cyclePlaybackSpeed()};col.addView(speedButton)
  col.addView(btn("继续上次播放"){resumeLastPlayback()})
  col.addView(btn("播放历史"){showHistory()})
  info=text("",13f)
  retryButton=btn("重新尝试播放"){val raw=activePlaybackUri;if(raw.isBlank()){toast("没有可重试的播放地址");return@btn};startPlayback(Uri.parse(raw),lastPlaybackTitle)}.apply{visibility=View.GONE}
  col.addView(retryButton)
  scroll=ScrollView(this).apply{addView(col)};mainScroll=scroll;setContentView(scroll)

 }
 private fun hideKeyboard(){
  val manager=getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
  manager?.hideSoftInputFromWindow(search.windowToken,0)
  search.clearFocus()
 }

 private fun searchPublicFilms(sortMode:Int=0){
  val q=search.text.toString().trim();if(q.isEmpty()){toast("请输入关键词");return}
  if(BuildConfig.METADATA_BASE_URL.isBlank()){
   results.removeAllViews()
   results.addView(text("在线资料服务尚未部署。你仍可播放手机本地视频、网络视频或导入自己的 M3U 播放列表。",14f))
   results.addView(btn("导入授权播放列表（M3U）"){val i=Intent(Intent.ACTION_OPEN_DOCUMENT).apply{addCategory(Intent.CATEGORY_OPENABLE);type="*/*"};startActivityForResult(i,pickPlaylist)})
   return
  }
  val yearValue=yearFilter.text.toString().trim()
  val languageValue=languageFilter.text.toString().trim().lowercase()
  val countryValue=countryFilter.text.toString().trim().uppercase()
  if(yearValue.isNotBlank() && (!yearValue.matches(Regex("\\d{4}")) || yearValue.toIntOrNull() !in 1888..2099)){
   toast("年份格式无效，请填写 1888 至 2099 的四位年份");return
  }
  if(languageValue.isNotBlank() && !languageValue.matches(Regex("[a-z]{2}"))){
   toast("语言代码应为两位代码，例如 en、ja、ko、zh");return
  }
  if(countryValue.isNotBlank() && !countryValue.matches(Regex("[A-Z]{2}"))){
   toast("国家/地区代码应为两位代码，例如 US、JP、KR、GB");return
  }
  tmdbLoading=false;tmdbQuery=q;tmdbYear=yearValue;tmdbLanguage=languageValue;tmdbCountry=countryValue;saveSearchTerm(q);tmdbPage=1;tmdbTotalPages=1;results.removeAllViews();fetchTmdbPage(append=false)
 }
 private fun refreshCatalogControls(){
  val active=mutableListOf<String>()
  yearFilter.text.toString().trim().takeIf{it.isNotBlank()}?.let{active.add("年份 $it")}
  languageFilter.text.toString().trim().takeIf{it.isNotBlank()}?.let{active.add("语言 ${it.uppercase()}")}
  countryFilter.text.toString().trim().takeIf{it.isNotBlank()}?.let{active.add("地区 ${it.uppercase()}")}
  catalogFilterButton.text=if(active.isEmpty())"筛选条件" else "筛选条件（${active.size}）"
  catalogFilterSummary.text=if(active.isEmpty())"未设置筛选条件" else "已启用："+active.joinToString(" · ")
  catalogSortButton.text="排序："+arrayOf("热度","评分","最新上映").getOrElse(tmdbSortMode){"热度"}
 }
 private fun showCatalogFilters(){
  val panel=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(8),dp(4),dp(8),0)}
  val year=EditText(this).apply{hint="年份（例如 2024）";inputType=InputType.TYPE_CLASS_NUMBER;maxLines=1;setText(yearFilter.text)}
  val language=EditText(this).apply{hint="语言代码（en / ja / ko / zh）";maxLines=1;setText(languageFilter.text)}
  val country=EditText(this).apply{hint="国家/地区代码（US / JP / KR / GB）";maxLines=1;setText(countryFilter.text)}
  panel.addView(text("年份",13f));panel.addView(year)
  panel.addView(text("语言",13f));panel.addView(language)
  panel.addView(text("国家/地区",13f));panel.addView(country)
  val dialog=AlertDialog.Builder(this).setTitle("筛选条件").setView(panel)
   .setNegativeButton("取消",null)
   .setNeutralButton("清除"){_,_->
    yearFilter.setText("");languageFilter.setText("");countryFilter.setText("")
    refreshCatalogControls()
    if(tmdbQuery.isNotBlank()){tmdbYear="";tmdbLanguage="";tmdbCountry="";tmdbLoading=false;tmdbPage=1;tmdbTotalPages=1;results.removeAllViews();fetchTmdbPage(false)}
    toast("筛选条件已清除")
   }
   .setPositiveButton("应用"){_,_->
    yearFilter.setText(year.text.toString().trim())
    languageFilter.setText(language.text.toString().trim())
    countryFilter.setText(country.text.toString().trim())
    refreshCatalogControls()
    if(tmdbQuery.isNotBlank())searchPublicFilms()
    else toast("筛选条件已保存，搜索时生效")
   }.create()
  dialog.show()
 }
 private fun showCatalogSortOptions(){
  val options=arrayOf("热度优先","评分优先","最新上映优先")
  AlertDialog.Builder(this).setTitle("搜索结果排序").setSingleChoiceItems(options,tmdbSortMode){dialog,which->
   tmdbSortMode=which
   refreshCatalogControls()
   val label=options[which]
   if(::results.isInitialized && tmdbQuery.isNotBlank()){tmdbPage=1;tmdbTotalPages=1;results.removeAllViews();fetchTmdbPage(false)}
   toast("排序方式：$label");dialog.dismiss()
  }.setNegativeButton("取消",null).show()
 }
 private fun loadMoreTmdbResults(){
  if(tmdbQuery.isBlank()){toast("请先搜索关键词");return}
  if(tmdbLoading){toast("正在查询，请稍候");return}
  if(tmdbPage>=tmdbTotalPages){toast("已经没有更多结果");return}
  tmdbPage++;fetchTmdbPage(append=true)
 }
 private fun fetchTmdbPage(append:Boolean){
  if(tmdbLoading){toast("正在查询，请稍候");return}
  tmdbLoading=true
  val q=tmdbQuery;val page=tmdbPage;val token=++searchRequestId
  thread {
   try{
    val cacheKey=q.lowercase().trim()+"|"+page
    val cached=synchronized(searchResponseCache){searchResponseCache[cacheKey]?.takeIf{System.currentTimeMillis()-it.first<300000L}?.second}
    val body=if(cached!=null)cached else {
     val uri=Uri.parse(BuildConfig.METADATA_BASE_URL.trimEnd('/')+"/v1/search/movie").buildUpon().appendQueryParameter("q",q).appendQueryParameter("page",page.toString()).build()
     val conn=(URL(uri.toString()).openConnection() as HttpURLConnection).apply{connectTimeout=12000;readTimeout=18000;requestMethod="GET";setRequestProperty("Accept","application/json")}
     val status=conn.responseCode
     val stream=if(status in 200..299)conn.inputStream else conn.errorStream
     val responseBody=stream?.bufferedReader()?.use{it.readText()} ?: ""
     conn.disconnect()
     if(status !in 200..299){
      val code=runCatching{JSONObject(responseBody).optString("error")}.getOrDefault("")
      val message=when(status){503->"天工影视在线资料服务尚未部署或尚未配置";429->"资料服务请求过于频繁，请稍后再试";502->"资料服务暂时无法连接上游，请稍后重试";401,403->"资料服务授权配置异常，请联系维护者";else->"资料搜索失败（HTTP "+status+"）"}
      throw IllegalStateException(if(code.isBlank())message else message+"（"+code+"）")
     }
     synchronized(searchResponseCache){searchResponseCache[cacheKey]=System.currentTimeMillis() to responseBody}
     responseBody
    }
    val response=JSONObject(body);val docs=response.optJSONArray("results") ?: JSONArray()
    val total=response.optInt("total_pages",1)
    runOnUiThread{
     if(token!=searchRequestId)return@runOnUiThread
     tmdbLoading=false
     if(!append)results.removeAllViews()
     tmdbTotalPages=total
     var count=0
     var adultTaggedCount=0
     val eligible=mutableListOf<JSONObject>()
     for(i in 0 until docs.length()){
      val item=docs.optJSONObject(i) ?: continue
      if(!item.optBoolean("adult",false))continue
      adultTaggedCount++
      val genres=item.optJSONArray("genre_ids");var animation=false
      if(genres!=null)for(g in 0 until genres.length())if(genres.optInt(g)==16)animation=true
      if(animation)continue
      val title=item.optString("title",item.optString("name",""));if(title.isBlank())continue
      val date=item.optString("release_date",item.optString("first_air_date","")).take(4)
      if(tmdbYear.isNotBlank() && date!=tmdbYear)continue
      val language=item.optString("original_language").lowercase()
      if(tmdbLanguage.isNotBlank() && language!=tmdbLanguage)continue
      if(tmdbCountry.isNotBlank() && !matchesCountry(item,tmdbCountry))continue
      eligible.add(item)
     }
     val ordered=when(tmdbSortMode){
      1->eligible.sortedByDescending{it.optDouble("vote_average",0.0)}
      2->eligible.sortedByDescending{it.optString("release_date",it.optString("first_air_date",""))}
      else->eligible.sortedByDescending{it.optDouble("popularity",0.0)}
     }
     for(item in ordered){
      val type="movie"
      val title=item.optString("title",item.optString("name",""))
      val date=item.optString("release_date",item.optString("first_air_date","")).take(4)
      val language=item.optString("original_language").lowercase()
      val overview=item.optString("overview")
      val card=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=android.view.Gravity.CENTER_VERTICAL;setPadding(0,dp(6),0,dp(6))}
      val poster=ImageView(this).apply{scaleType=ImageView.ScaleType.CENTER_CROP;setBackgroundColor(Color.LTGRAY)}
      card.addView(poster,LinearLayout.LayoutParams(dp(88),dp(128)))
      val details=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(10),0,0,0)}
      details.addView(btn(title){if(!tryPlayMatchingPlaylistItem(title))showCatalogDetails(item)})
      details.addView(text(listOf(type.uppercase(),date,language.uppercase(),if(item.has("vote_average")) "评分 "+String.format("%.1f",item.optDouble("vote_average")) else "").filter{it.isNotBlank()}.joinToString(" · "),12f))
      details.addView(text(overview,12f))
      details.addView(btn(if(isFavorite(item.optString("id"))) "★ 已收藏" else "☆ 收藏"){toggleFavorite(item.optString("id"),title,item)})
      card.addView(details,LinearLayout.LayoutParams(0,ViewGroup.LayoutParams.WRAP_CONTENT,1f))
      results.addView(card)
      loadPoster(poster,item.optString("poster_path"))
      count++
     }
     if(count==0){
      val reason=if(adultTaggedCount==0) "本页没有返回带成人级标记（adult=true）的电影。TMDB 的成人标记覆盖有限，这不代表关键词下不存在其他成人影视资料。" else "本页有 "+adultTaggedCount+" 条成人标记候选，但没有符合当前年份、语言或地区筛选的结果。"
      results.addView(text(reason,14f))
     } else {
      results.addView(text("本页成人标记候选："+adultTaggedCount+" 条；筛选后显示："+count+" 条。",12f))
     }
     results.addView(text("第 "+tmdbPage+" / "+tmdbTotalPages+" 页",12f))
     if(tmdbPage<tmdbTotalPages)results.addView(btn("加载更多结果"){loadMoreTmdbResults()})
    }
   }catch(e:Exception){runOnUiThread{if(token==searchRequestId){tmdbLoading=false;if(!append)results.removeAllViews();results.addView(text(e.message?.take(220) ?: "资料库查询失败，请检查网络后重试。"));results.addView(btn("重试本页"){fetchTmdbPage(append)})}}}
  }
 }
 private fun loadPoster(view:ImageView,path:String){
  if(path.isBlank()){view.setImageDrawable(null);return}
  val imageUrl="https://image.tmdb.org/t/p/w185"+path
  view.tag=imageUrl
  synchronized(posterCache){
   val cached=posterCache[imageUrl]
   if(cached!=null){view.setImageBitmap(cached);return}
   if(!posterPending.add(imageUrl))return
  }
  thread {
   var bitmap:Bitmap?=null
   try{
    val conn=(URL(imageUrl).openConnection() as HttpURLConnection).apply{connectTimeout=8000;readTimeout=10000;instanceFollowRedirects=true}
    try{bitmap=conn.inputStream.use{BitmapFactory.decodeStream(it)}}finally{conn.disconnect()}
   }catch(_:Exception){}
   synchronized(posterCache){
    posterPending.remove(imageUrl)
    if(bitmap!=null)posterCache[imageUrl]=bitmap!!
   }
   if(bitmap!=null)runOnUiThread{if(view.tag==imageUrl)view.setImageBitmap(bitmap)}
  }
 }
 private fun matchesCountry(item:JSONObject,country:String):Boolean{
  // A spoken language is not proof of a production country. Only accept
  // explicit country metadata to avoid false positives (for example English != US).
  val origins=item.optJSONArray("origin_country")
  if(origins!=null)for(i in 0 until origins.length())if(origins.optString(i).equals(country,true))return true
  val production=item.optJSONArray("production_countries")
  if(production!=null)for(i in 0 until production.length()){
   val code=production.optJSONObject(i)?.optString("iso_3166_1","") ?: ""
   if(code.equals(country,true))return true
  }
  return false
 }
 private fun saveSearchTerm(term:String){
  val values=prefs.getString("search_terms","")?.split("\n")?.filter{it.isNotBlank()}?.toMutableList() ?: mutableListOf()
  values.remove(term);values.add(0,term)
  prefs.edit().putString("search_terms",values.take(20).joinToString("\n")).apply()
 }
 private fun showSearchHistory(){
  val values=prefs.getString("search_terms","")?.split("\n")?.filter{it.isNotBlank()} ?: emptyList()
  if(values.isEmpty()){toast("暂无搜索历史");return}
  AlertDialog.Builder(this).setTitle("搜索历史").setItems(values.toTypedArray()){_,which->
   search.setText(values[which]);search.setSelection(search.text.length);searchPublicFilms()
  }.setNegativeButton("关闭",null).setNeutralButton("清空"){_,_->prefs.edit().remove("search_terms").apply()}.show()
 }
 private fun normalizeCatalogTitle(value:String):String{
  val cleaned=value.lowercase()
   .replace(Regex("\\.(m3u8|mp4|mkv|avi|mov)$",RegexOption.IGNORE_CASE),"")
   .replace(Regex("(?i)(1080p|720p|2160p|4k|web[- ]?dl|blu[- ]?ray|x264|x265|h264|h265|中字|中文字幕|高清|超清|完整版|未删减)"),"")
  return cleaned.filter{it.isLetterOrDigit()}
 }
 private fun playlistTitleScore(catalogTitle:String,playlistTitle:String):Int{
  val a=normalizeCatalogTitle(catalogTitle);val b=normalizeCatalogTitle(playlistTitle)
  if(a.isBlank()||b.isBlank())return 0
  if(a==b)return 100
  val shorter=minOf(a.length,b.length);val longer=maxOf(a.length,b.length)
  if(shorter>=5 && (a.contains(b)||b.contains(a)))return 90+(shorter*10/longer)
  if(shorter<6 || longer>shorter*1.18)return 0
  val previous=IntArray(b.length+1){it}
  for(i in 1..a.length){
   val current=IntArray(b.length+1);current[0]=i
   for(j in 1..b.length){
    val cost=if(a[i-1]==b[j-1])0 else 1
    current[j]=minOf(current[j-1]+1,previous[j]+1,previous[j-1]+cost)
   }
   for(j in previous.indices)previous[j]=current[j]
  }
  val distance=previous[b.length]
  return if(1.0-distance.toDouble()/longer>=0.88) 80+(10-distance) else 0
 }
 private fun tryPlayMatchingPlaylistItem(title:String):Boolean{
  val entries=try{JSONArray(prefs.getString("playlist_json","[]") ?: "[]")}catch(_:Exception){JSONArray()}
  val ranked=(0 until entries.length()).mapNotNull{index->
   val item=entries.optJSONObject(index) ?: return@mapNotNull null
   val score=playlistTitleScore(title,item.optString("title"))
   if(score>0) Pair(item,score) else null
  }.sortedByDescending{it.second}
  if(ranked.isEmpty())return false
  val exact=ranked.filter{it.second>=100}
  val candidates=if(exact.isNotEmpty())exact else ranked.take(8)
  if(exact.size==1){
   val item=exact[0].first
   val uri=runCatching{Uri.parse(item.optString("uri"))}.getOrNull()
   if(uri!=null && uri.scheme=="https" && !uri.host.isNullOrBlank()){startPlayback(uri,title);return true}
   toast("播放地址无效，请重新导入播放列表");return true
  }
  val labels=candidates.mapIndexed{index,pair->
   val item=pair.first
   val score=pair.second.coerceAtMost(100)
   val host=runCatching{Uri.parse(item.optString("uri")).host}.getOrNull() ?: "未知来源"
   (index+1).toString()+". "+item.optString("title","视频")+"  · 匹配 "+score+"% · "+host
  }.toTypedArray()
  val dialogTitle=if(exact.isNotEmpty())"选择完全匹配的播放资源" else "选择相似匹配的播放资源"
  AlertDialog.Builder(this).setTitle(dialogTitle).setItems(labels){_,which->
   val selected=candidates[which].first
   val uri=runCatching{Uri.parse(selected.optString("uri"))}.getOrNull()
   if(uri!=null && uri.scheme=="https" && !uri.host.isNullOrBlank())startPlayback(uri,title) else toast("播放地址无效，请重新导入播放列表")
  }.setNegativeButton("取消",null).show()
  return true
 }
 private fun showCatalogDetails(item:JSONObject){
  val id=item.optString("id")
  val title=item.optString("title",item.optString("name","影片"))
  val loading=ProgressBar(this)
  val dialog=AlertDialog.Builder(this).setTitle(title).setView(loading).setNegativeButton("关闭",null).create()
  dialog.show()
  thread {
   try{
    val detail=synchronized(movieDetailCache){movieDetailCache[id]?.let{JSONObject(it.toString())}}
     ?: persistentMovieDetail(id) ?: run {
     val uri=Uri.parse(BuildConfig.METADATA_BASE_URL.trimEnd('/')+"/v1/movie/"+id)
     val conn=(URL(uri.toString()).openConnection() as HttpURLConnection).apply{connectTimeout=10000;readTimeout=15000;requestMethod="GET"}
     val status=conn.responseCode
     val stream=if(status in 200..299)conn.inputStream else conn.errorStream
     val body=stream?.bufferedReader()?.use{it.readText()} ?: ""
     conn.disconnect()
     if(status !in 200..299){val code=runCatching{JSONObject(body).optString("error")}.getOrDefault("");val message=when(status){503->"天工影视在线资料服务尚未部署或尚未配置";429->"资料服务请求过于频繁，请稍后再试";502->"资料服务暂时无法连接上游，请稍后重试";401,403->"资料服务授权配置异常，请联系维护者";else->"影片详情获取失败（HTTP "+status+"）"};throw IllegalStateException(if(code.isBlank())message else message+"（"+code+"）")}
     JSONObject(body).also{obj->
      synchronized(movieDetailCache){movieDetailCache[id]=JSONObject(obj.toString())}
      persistMovieDetail(id,obj)
     }
    }
    val countries=detail.optJSONArray("production_countries") ?: JSONArray()
    val countryNames=(0 until countries.length()).mapNotNull{countries.optJSONObject(it)?.optString("name")?.takeIf{n->n.isNotBlank()}}.joinToString("、")
    val genres=detail.optJSONArray("genres") ?: JSONArray()
    val genreNames=(0 until genres.length()).mapNotNull{genres.optJSONObject(it)?.optString("name")?.takeIf{n->n.isNotBlank()}}.joinToString("、")
    val runtime=detail.optInt("runtime",0)
    val runtimeText=if(runtime>0) "片长："+runtime+" 分钟" else ""
    val date=detail.optString("release_date",item.optString("release_date")).take(10)
    val adult=if(detail.optBoolean("adult",item.optBoolean("adult",false))) "成人级标记：是（TMDB）" else "成人级标记：否（TMDB）"
    val rating=if(detail.has("vote_average")) "评分："+String.format("%.1f / 10",detail.optDouble("vote_average")) else ""
    val popularity=if(detail.has("popularity")) "热度："+String.format("%.1f",detail.optDouble("popularity")) else ""
    val language=detail.optString("original_language",item.optString("original_language")).uppercase()
    val releases=detail.optJSONObject("release_dates")?.optJSONArray("results") ?: JSONArray()
    val certificationLines=mutableListOf<String>()
    for(i in 0 until releases.length()){
     val region=releases.optJSONObject(i) ?: continue
     val code=region.optString("iso_3166_1")
     val dates=region.optJSONArray("release_dates") ?: continue
     val certs=(0 until dates.length()).mapNotNull{dates.optJSONObject(it)?.optString("certification")?.takeIf{v->v.isNotBlank()}}.distinct()
     if(certs.isNotEmpty())certificationLines.add(code+"："+certs.joinToString(" / "))
    }
    if(isFavorite(id)){
     val metadata=favoriteMetadata()
     metadata.put(id,JSONObject(detail.toString()))
     prefs.edit().putString("favorite_metadata_json",metadata.toString()).apply()
    }
    val overview=detail.optString("overview").ifBlank{"暂无简介"}
    val lines=listOf(date,language,adult,runtimeText,if(countryNames.isNotBlank()) "制作国家/地区："+countryNames else "",if(genreNames.isNotBlank()) "类型："+genreNames else "",if(certificationLines.isNotEmpty()) "地区发行分级：\n"+certificationLines.joinToString("\n") else "地区发行分级：资料库未提供",rating,popularity,overview).filter{it.isNotBlank()}
    runOnUiThread{if(!isFinishing){dialog.dismiss();AlertDialog.Builder(this).setTitle(title).setMessage(lines.joinToString("\n\n")).setPositiveButton("关闭",null).show()}}
   }catch(e:Exception){runOnUiThread{if(!isFinishing){dialog.dismiss();AlertDialog.Builder(this).setTitle(title).setMessage(e.message ?: "影片详情暂时无法获取").setPositiveButton("关闭",null).show()}}}
  }
 }

 private fun showPersonDetails(item:JSONObject){
  val name=item.optString("name","演员")
  val known=item.optJSONArray("known_for")
  val works=ArrayList<String>()
  if(known!=null)for(i in 0 until known.length()){
   val work=known.optJSONObject(i) ?: continue
   if(work.optBoolean("adult",false))continue
   val title=work.optString("title",work.optString("name",""))
   if(title.isNotBlank())works.add(title)
  }
  val bio=item.optString("known_for_department").ifBlank{"演职人员"}
  val details=bio+"\n\n代表作品："+works.distinct().joinToString("、").ifBlank{"暂无资料"}
  AlertDialog.Builder(this).setTitle(name).setMessage(details).setPositiveButton("关闭",null).show()
 }
 private fun loadMoreArchiveResults(){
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
 private fun persistentMovieDetail(id:String):JSONObject?{
  if(id.isBlank())return null
  return runCatching{
   val cache=JSONObject(prefs.getString("movie_detail_cache_json","{}") ?: "{}")
   cache.optJSONObject(id)?.let{JSONObject(it.toString())}
  }.getOrNull()
 }
 private fun persistMovieDetail(id:String,detail:JSONObject){
  if(id.isBlank())return
  runCatching{
   val cache=JSONObject(prefs.getString("movie_detail_cache_json","{}") ?: "{}")
   cache.put(id,JSONObject(detail.toString()))
   while(cache.length()>80){
    val keys=cache.keys()
    if(!keys.hasNext())break
    cache.remove(keys.next())
   }
   prefs.edit().putString("movie_detail_cache_json",cache.toString()).apply()
  }
 }
 private fun favoriteMetadata():JSONObject = try{JSONObject(prefs.getString("favorite_metadata_json","{}") ?: "{}")}catch(_:Exception){JSONObject()}
 private fun toggleFavorite(id:String,title:String,item:JSONObject?=null){
  val set=favorites();val old=set.firstOrNull{it.substringBefore("|")==id}
  val metadata=favoriteMetadata()
  if(old!=null){set.remove(old);metadata.remove(id)}
  else{
   set.add(id+"|"+title.replace("|"," "))
   if(item!=null)metadata.put(id,JSONObject(item.toString()))
  }
  prefs.edit().putStringSet("favorites",set).putString("favorite_metadata_json",metadata.toString()).apply()
 }
 private fun showFavorites(){
  results.removeAllViews()
  val list=favorites().sortedBy{it.substringAfter("|",it).lowercase()}
  if(list.isEmpty()){results.addView(text("还没有收藏影片。"));return}
  val metadata=favoriteMetadata()
  for(entry in list){
   val id=entry.substringBefore("|");val title=entry.substringAfter("|",id)
   val saved=metadata.optJSONObject(id)?.let{JSONObject(it.toString())}
   val line=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=android.view.Gravity.CENTER_VERTICAL}
   line.addView(btn(title){if(saved!=null)showCatalogDetails(saved) else toast("这是旧版收藏记录，暂无影片详情缓存；请重新搜索后收藏。")},LinearLayout.LayoutParams(0,dp(52),1f))
   line.addView(btn("取消收藏"){toggleFavorite(id,title);showFavorites()})
   results.addView(line)
  }
 }
 override fun onPause(){if(::player.isInitialized){savePlaybackProgress();playbackHandler.removeCallbacks(progressSaver);playbackHandler.removeCallbacks(uiProgressUpdater);player.keepScreenOn=false};super.onPause()}
 override fun onStop(){
  if(::player.isInitialized && player.isPlaying){savePlaybackProgress();resumeAfterBackground=true;player.pause()}
  runCatching{writeAutomaticLocalBackup()}
  super.onStop()
 }
 private fun buildBackupPayload():JSONObject{
  val fav=JSONArray()
  favorites().sorted().forEach{fav.put(it)}
  return JSONObject()
   .put("format","tiangong-film-backup")
   .put("schema_version",1)
   .put("created_at",System.currentTimeMillis())
   .put("favorites",fav)
   .put("favorite_metadata",favoriteMetadata())
   .put("movie_detail_cache",JSONObject(prefs.getString("movie_detail_cache_json","{}") ?: "{}"))
   .put("history_json",JSONArray(prefs.getString("history_json","[]") ?: "[]"))
   .put("playlist_json",JSONArray(prefs.getString("playlist_json","[]") ?: "[]"))
   .put("playlist_snapshots",playlistSnapshots())
   .put("active_playlist_snapshot_name",prefs.getString("active_playlist_snapshot_name","") ?: "")
   .put("search_terms",prefs.getString("search_terms","") ?: "")
   .put("last_uri",prefs.getString("last_uri","") ?: "")
 }
 @Synchronized private fun writeAutomaticLocalBackup(){
  val payload=buildBackupPayload()
  val checksum=java.security.MessageDigest.getInstance("SHA-256")
   .digest(payload.toString().toByteArray(Charsets.UTF_8))
   .joinToString(""){"%02x".format(it)}
  payload.put("sha256",checksum)
  val directory=java.io.File(filesDir,"automatic-backups")
  if(!directory.exists() && !directory.mkdirs())throw IllegalStateException("无法创建自动备份目录")
  val current=java.io.File(directory,"latest.json")
  val previous=java.io.File(directory,"previous.json")
  val temporary=java.io.File(directory,"latest.json.tmp")
  temporary.writeText(payload.toString(2),Charsets.UTF_8)
  if(previous.exists() && !previous.delete())throw IllegalStateException("无法清理旧备份")
  if(current.exists() && !current.renameTo(previous))throw IllegalStateException("无法轮换旧备份")
  if(!temporary.renameTo(current)){
   if(previous.exists() && !current.exists())previous.renameTo(current)
   throw IllegalStateException("无法提交新备份")
  }
  prefs.edit().putLong("last_automatic_backup_at",System.currentTimeMillis()).apply()
 }
 override fun onResume(){
  super.onResume()
  val now=System.currentTimeMillis()
  val lastBackup=prefs.getLong("last_automatic_backup_at",0L)
  if(now-lastBackup>=6L*60L*60L*1000L && automaticBackupInProgress.compareAndSet(false,true)){
   Thread{
    try{writeAutomaticLocalBackup()}
    catch(_:Throwable){}
    finally{automaticBackupInProgress.set(false)}
   } .start()
  }
  if(!::player.isInitialized)return
  if(resumeAfterBackground && activePlaybackUri.isNotBlank()){
   resumeAfterBackground=false
   runCatching{player.start()}.onFailure{info.text="返回应用后无法自动继续播放，请点击重新尝试播放"}
  }
  if(player.isPlaying){
   player.keepScreenOn=true
   playbackHandler.removeCallbacks(progressSaver);playbackHandler.postDelayed(progressSaver,5000)
   playbackHandler.removeCallbacks(uiProgressUpdater);playbackHandler.post(uiProgressUpdater)
  }
 }
 private fun savePlaybackProgress(){
  if(!::player.isInitialized || activePlaybackUri.isBlank())return
  val position=runCatching{player.currentPosition}.getOrDefault(0)
  val duration=runCatching{player.duration}.getOrDefault(0)
  // During MediaPlayer error/teardown Android may report 0/0. Do not erase a
  // previously saved resume point with an unavailable position.
  if(position<=0 && duration<=0)return
  val history=try{JSONArray(prefs.getString("history_json","[]") ?: "[]")}catch(_:Exception){JSONArray()}
  val updated=JSONArray()
  for(i in 0 until history.length()){
   val item=history.optJSONObject(i) ?: continue
   if(item.optString("uri")==activePlaybackUri){
    if(position>0 || item.optInt("position_ms",0)<=0)item.put("position_ms",position.coerceAtLeast(0))
    if(duration>0)item.put("duration_ms",duration)
    item.put("progress_saved_at",System.currentTimeMillis())
   }
   updated.put(item)
  }
  prefs.edit().putString("history_json",updated.toString()).apply()
 }
 private var playbackLoadToken=0
 private var playbackRetryCount=0
 private var pendingPlaybackRetry:Runnable?=null
 private val playbackLoadTimeout=object:Runnable{
  override fun run(){
   if(!::info.isInitialized || !::retryButton.isInitialized)return
   if(info.text.toString()=="正在加载视频…"){
    if(activePlaybackUri.isNotBlank() && playbackRetryCount<2){
     playbackRetryCount++
     val attempt=playbackRetryCount
     val raw=activePlaybackUri
     val title=lastPlaybackTitle
     val failedToken=playbackLoadToken
     info.text="视频加载超时，${attempt}/2 次自动重试中…"
     retryButton.visibility=View.GONE
     val retry=Runnable{
      pendingPlaybackRetry=null
      if(activePlaybackUri==raw && playbackLoadToken==failedToken){
       startPlayback(Uri.parse(raw),title,automaticRetry=true)
      }
     }
     pendingPlaybackRetry=retry
     playbackHandler.postDelayed(retry,if(attempt==1)2000L else 5000L)
    }else{
     info.text="加载超时：已达到自动重试上限，请检查网络或尝试其他播放地址"
     retryButton.visibility=View.VISIBLE
     player.keepScreenOn=false
    }
   }
  }
 }
 private val progressSaver=object:Runnable{
  override fun run(){if(::player.isInitialized && activePlaybackUri.isNotBlank()){if(player.isPlaying)savePlaybackProgress();playbackHandler.postDelayed(this,5000)}}
 }
 private fun clearSavedProgress(uri:String){
  val history=try{JSONArray(prefs.getString("history_json","[]") ?: "[]")}catch(_:Exception){JSONArray()}
  val updated=JSONArray()
  for(i in 0 until history.length()){val item=history.optJSONObject(i) ?: continue;if(item.optString("uri")==uri){item.put("position_ms",0);item.put("duration_ms",0)};updated.put(item)}
  prefs.edit().putString("history_json",updated.toString()).apply()
 }
 private fun cyclePlaybackSpeed(){
  playbackSpeedIndex=(playbackSpeedIndex+1)%playbackSpeeds.size
  val speed=playbackSpeeds[playbackSpeedIndex]
  speedButton.text="速度 "+String.format("%.2f",speed)+"×"
  runCatching{
   if(android.os.Build.VERSION.SDK_INT>=23)activeMediaPlayer?.playbackParams=android.media.PlaybackParams().setSpeed(speed)
  }.onFailure{toast("当前视频暂不支持变速播放")}
 }
 private fun applyPlaybackSpeed(media:android.media.MediaPlayer){
  activeMediaPlayer=media
  if(android.os.Build.VERSION.SDK_INT>=23)runCatching{media.playbackParams=android.media.PlaybackParams().setSpeed(playbackSpeeds[playbackSpeedIndex])}
 }
 private fun seekBy(delta:Int){
  if(!::player.isInitialized || player.duration<=0){toast("视频尚未准备好");return}
  val target=(player.currentPosition.toLong()+delta).coerceIn(0L,player.duration.toLong()).toInt()
  player.seekTo(target);updateProgressUi()
 }
 private fun updateProgressUi(){
  if(!::player.isInitialized || !::seekBar.isInitialized)return
  val duration=runCatching{player.duration}.getOrDefault(0)
  val position=runCatching{player.currentPosition}.getOrDefault(0)
  if(duration>0){if(!userSeeking)seekBar.progress=((position.toLong()*1000L)/duration).toInt().coerceIn(0,1000);progressLabel.text=formatTime(position.toLong())+" / "+formatTime(duration.toLong())}
 }
 private val uiProgressUpdater=object:Runnable{
  override fun run(){if(::player.isInitialized){updateProgressUi();if(activePlaybackUri.isNotBlank())playbackHandler.postDelayed(this,500)}}
 }
 private fun applyImmersiveFullscreen(){
  if(fullscreen)window.decorView.systemUiVisibility=View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
 }
 private fun toggleFullscreen(){
  if(!fullscreen){
   (player.parent as? ViewGroup)?.removeView(player)
   requestedOrientation=ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
   player.layoutParams=ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.MATCH_PARENT)
   val frame=FrameLayout(this)
   frame.addView(player,FrameLayout.LayoutParams(-1,-1))
   val exit=Button(this).apply{
    text="退出全屏"
    textSize=13f
    alpha=0.88f
    setOnClickListener{exitFullscreen()}
   }
   frame.addView(exit,FrameLayout.LayoutParams(-2,-2,Gravity.TOP or Gravity.END).apply{setMargins(0,dp(18),dp(18),0)})
   val controls=LinearLayout(this).apply{
    orientation=LinearLayout.HORIZONTAL
    setPadding(dp(8),dp(4),dp(8),dp(4))
    setBackgroundColor(Color.argb(150,0,0,0))
    addView(btn("⏪ 15秒"){seekBy(-15000);scheduleFullscreenControlsHide()},LinearLayout.LayoutParams(0,dp(48),1f))
    addView(btn("暂停 / 继续"){if(player.isPlaying)player.pause() else player.start();if(player.isPlaying)scheduleFullscreenControlsHide() else playbackHandler.removeCallbacks(fullscreenControlsHide)},LinearLayout.LayoutParams(0,dp(48),1f))
    addView(btn("⏩ 15秒"){seekBy(15000);scheduleFullscreenControlsHide()},LinearLayout.LayoutParams(0,dp(48),1f))
   }
   fullscreenControls=controls
   frame.addView(controls,FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM).apply{setMargins(dp(12),0,dp(12),dp(18))})
   frame.setOnClickListener{
    if(controls.visibility==View.VISIBLE){controls.visibility=View.GONE;playbackHandler.removeCallbacks(fullscreenControlsHide)}
    else{controls.visibility=View.VISIBLE;scheduleFullscreenControlsHide()}
   }
   player.setOnClickListener{
    if(controls.visibility==View.VISIBLE){controls.visibility=View.GONE;playbackHandler.removeCallbacks(fullscreenControlsHide)}
    else{controls.visibility=View.VISIBLE;scheduleFullscreenControlsHide()}
   }
   setContentView(frame)
   fullscreen=true
   applyImmersiveFullscreen()
   scheduleFullscreenControlsHide()
  }else{exitFullscreen()}
 }
 private fun exitFullscreen(){
  if(!fullscreen)return
  playbackHandler.removeCallbacks(fullscreenControlsHide)
  fullscreenControls=null
  player.setOnClickListener(null)
  (player.parent as? ViewGroup)?.removeView(player)
  requestedOrientation=ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
  player.layoutParams=LinearLayout.LayoutParams(-1,dp(220))
  mainScroll.post { 
   val root=mainScroll.getChildAt(0) as? LinearLayout
   if(root!=null){val index=root.indexOfChild(player).takeIf{it>=0} ?: root.childCount;root.addView(player,index)}
   setContentView(mainScroll)
   window.decorView.systemUiVisibility=View.SYSTEM_UI_FLAG_VISIBLE
  }
  fullscreen=false
 }
 override fun onBackPressed(){if(fullscreen){exitFullscreen()}else{super.onBackPressed()}}
 override fun onWindowFocusChanged(hasFocus:Boolean){
  super.onWindowFocusChanged(hasFocus)
  if(hasFocus)applyImmersiveFullscreen()
 }


 private fun playUrl(raw:String){
  val u=runCatching{Uri.parse(raw.trim())}.getOrNull()
  if(u==null||u.scheme!="https"||u.host.isNullOrBlank()){toast("请输入有效的 HTTPS 视频地址");return}
  startPlayback(u)
 }
 private fun startPlayback(u:Uri,title:String=u.lastPathSegment ?: "视频",automaticRetry:Boolean=false){
  if(u.scheme!="https" && u.scheme!="content"){toast("播放地址必须是有效的 HTTPS 或本地授权文件");return}
  if(u.scheme=="https" && u.host.isNullOrBlank()){toast("播放地址域名无效");return}
  val raw=u.toString()
  if(!automaticRetry && activePlaybackUri.isNotBlank() && activePlaybackUri!=raw)savePlaybackProgress()
  playbackHandler.removeCallbacks(progressSaver)
  playbackHandler.removeCallbacks(uiProgressUpdater)
  if(!automaticRetry)playbackRetryCount=0
  pendingPlaybackRetry?.let{playbackHandler.removeCallbacks(it)}
  pendingPlaybackRetry=null
  playbackLoadToken++
  playbackHandler.removeCallbacks(playbackLoadTimeout)
  lastPlaybackTitle=title
  if(::retryButton.isInitialized)retryButton.visibility=View.GONE
  val oldHistory=try{JSONArray(prefs.getString("history_json","[]") ?: "[]")}catch(_:Exception){JSONArray()}
  var resume=0
  for(i in 0 until oldHistory.length()){val item=oldHistory.optJSONObject(i) ?: continue;if(item.optString("uri")==raw){resume=item.optInt("position_ms",0);break}}
  activePlaybackUri=raw;pendingResumeMs=resume.coerceAtLeast(0)
  player.setOnPreparedListener{media->
   playbackHandler.removeCallbacks(playbackLoadTimeout)
   if(::retryButton.isInitialized)retryButton.visibility=View.GONE
   playbackRetryCount=0
   media.isLooping=false;player.keepScreenOn=true;applyPlaybackSpeed(media)
   val duration=media.duration
   if(pendingResumeMs>5000 && duration>0 && pendingResumeMs<duration-5000){player.seekTo(pendingResumeMs);info.text="已恢复上次进度：${pendingResumeMs/60000} 分钟"}else{info.text="正在播放：${title}"}
   player.start();playbackHandler.removeCallbacks(progressSaver);playbackHandler.postDelayed(progressSaver,5000);playbackHandler.removeCallbacks(uiProgressUpdater);playbackHandler.post(uiProgressUpdater)
  }
  player.setOnCompletionListener{activeMediaPlayer=null;player.keepScreenOn=false;playbackHandler.removeCallbacks(progressSaver);playbackHandler.removeCallbacks(uiProgressUpdater);updateProgressUi();clearSavedProgress(raw);info.text="播放完成：${title}"}
  player.setOnErrorListener{_,what,extra->
   playbackHandler.removeCallbacks(playbackLoadTimeout)
   activeMediaPlayer=null;player.keepScreenOn=false
   playbackHandler.removeCallbacks(progressSaver);playbackHandler.removeCallbacks(uiProgressUpdater);savePlaybackProgress()
   val reason=when(what){
    android.media.MediaPlayer.MEDIA_ERROR_SERVER_DIED->"播放服务意外中断"
    android.media.MediaPlayer.MEDIA_ERROR_NOT_VALID_FOR_PROGRESSIVE_PLAYBACK->"该地址不是可渐进播放的视频文件"
    android.media.MediaPlayer.MEDIA_ERROR_IO->"网络读取失败，请检查地址或网络"
    android.media.MediaPlayer.MEDIA_ERROR_MALFORMED->"视频格式或媒体数据损坏"
    android.media.MediaPlayer.MEDIA_ERROR_UNSUPPORTED->"设备不支持该视频编码格式"
    else->"视频源不可用或格式不受支持"
   }
   val transientPlaybackError=what==android.media.MediaPlayer.MEDIA_ERROR_IO ||
    what==android.media.MediaPlayer.MEDIA_ERROR_SERVER_DIED
   if(transientPlaybackError && playbackRetryCount<2){
    playbackRetryCount++
    val attempt=playbackRetryCount
    val failedToken=playbackLoadToken
    val retryReason=if(what==android.media.MediaPlayer.MEDIA_ERROR_IO)"网络读取中断" else "播放服务暂时中断"
    info.text="$retryReason，${attempt}/2 次自动重试中…"
    if(::retryButton.isInitialized)retryButton.visibility=View.GONE
    val retry=Runnable{
     pendingPlaybackRetry=null
     if(activePlaybackUri==raw && playbackLoadToken==failedToken){
      startPlayback(Uri.parse(raw),title,automaticRetry=true)
     }
    }
    pendingPlaybackRetry=retry
    playbackHandler.postDelayed(retry,if(attempt==1)2000L else 5000L)
   }else{
    info.text="播放失败：$reason（错误 $what/$extra）"
    if(::retryButton.isInitialized)retryButton.visibility=View.VISIBLE
   }
   true
  }
  prefs.edit().putString("last_uri",raw).apply()
  val updated=JSONArray()
  var existing:JSONObject?=null
  for(i in 0 until oldHistory.length()){
   val item=oldHistory.optJSONObject(i) ?: continue
   if(item.optString("uri")==raw){existing=JSONObject(item.toString());continue}
   if(updated.length()<19)updated.put(item)
  }
  val entry=existing ?: JSONObject()
  entry.put("title",title).put("uri",raw).put("position_ms",resume)
   .put("last_played_at",System.currentTimeMillis())
   .put("play_count",entry.optInt("play_count",0)+if(automaticRetry)0 else 1)
  updated.put(0,entry)
  prefs.edit().putString("history_json",updated.toString()).apply()
  info.text="正在加载视频…"
  playbackHandler.postDelayed(playbackLoadTimeout,30000)
  player.setVideoURI(u);player.post{scroll.smoothScrollTo(0,player.top)}
 }
 override fun onDestroy(){
  if(::player.isInitialized){
   savePlaybackProgress()
   player.keepScreenOn=false
   runCatching{player.stopPlayback()}
  }
  pendingPlaybackRetry?.let{playbackHandler.removeCallbacks(it)}
  pendingPlaybackRetry=null
  playbackHandler.removeCallbacks(playbackLoadTimeout)
  playbackHandler.removeCallbacks(progressSaver)
  playbackHandler.removeCallbacks(uiProgressUpdater)
  activeMediaPlayer=null
  super.onDestroy()
 }
 @Deprecated("Deprecated in Android")
 override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?){
  super.onActivityResult(requestCode,resultCode,data)
  if(resultCode!=RESULT_OK)return
  val uri=data?.data ?: return
  when(requestCode){
   pickVideo->{runCatching{contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)};startPlayback(uri)}
   pickPlaylist->{runCatching{contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)};importPlaylist(uri)}
   exportBackupRequest->writeUserBackup(uri)
   importBackupRequest->readUserBackup(uri)
   exportPlaylistRequest->writePlaylistExport(uri)
  }
 }
 private fun exportUserBackup(){
  val intent=Intent(Intent.ACTION_CREATE_DOCUMENT).apply{
   addCategory(Intent.CATEGORY_OPENABLE);type="application/json"
   putExtra(Intent.EXTRA_TITLE,"TianGongFilm-backup-${System.currentTimeMillis()}.json")
  }
  startActivityForResult(intent,exportBackupRequest)
 }
 private fun writeUserBackup(uri:Uri){
  runCatching{
   val backup=buildBackupPayload()
   val checksum=java.security.MessageDigest.getInstance("SHA-256")
    .digest(backup.toString().toByteArray(Charsets.UTF_8))
    .joinToString(""){"%02x".format(it)}
   backup.put("sha256",checksum)
   contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use{it.write(backup.toString(2))}
    ?: throw IllegalStateException("无法创建备份文件")
   toast("数据备份已导出")
  }.onFailure{toast("备份导出失败："+(it.message ?: "未知错误"))}
 }
 private fun restoreAutomaticLocalBackup(){
  runCatching{
   val directory=java.io.File(filesDir,"automatic-backups")
   val candidates=listOf(java.io.File(directory,"latest.json"),java.io.File(directory,"previous.json"))
   var selected:JSONObject?=null
   var lastError:Throwable?=null
   for(file in candidates){
    if(!file.isFile || file.length()<=0L || file.length()>5L*1024L*1024L)continue
    try{
     val backup=JSONObject(file.readText(Charsets.UTF_8))
     require(backup.optString("format")=="tiangong-film-backup"){"备份格式错误"}
     require(backup.optInt("schema_version")==1){"备份版本不支持"}
     val supplied=backup.optString("sha256","")
     require(supplied.matches(Regex("[0-9a-fA-F]{64}"))){"缺少有效 SHA256"}
     val payload=JSONObject(backup.toString()).apply{remove("sha256")}
     val actual=java.security.MessageDigest.getInstance("SHA-256")
      .digest(payload.toString().toByteArray(Charsets.UTF_8))
      .joinToString(""){"%02x".format(it)}
     require(actual.equals(supplied,true)){"SHA256 校验失败"}
     selected=backup
     break
    }catch(error:Throwable){lastError=error}
   }
   val backup=selected ?: throw IllegalStateException(lastError?.message ?: "没有可用的自动备份")
   val fav=backup.optJSONArray("favorites") ?: JSONArray()
   val metadata=backup.optJSONObject("favorite_metadata") ?: JSONObject()
   val detailCache=backup.optJSONObject("movie_detail_cache") ?: JSONObject()
   val history=backup.optJSONArray("history_json") ?: JSONArray()
   val playlist=backup.optJSONArray("playlist_json") ?: JSONArray()
   val snapshots=backup.optJSONObject("playlist_snapshots") ?: JSONObject()
   require(fav.length()<=5000 && history.length()<=1000 && playlist.length()<=10000 && snapshots.length()<=100){"自动备份记录超出限制"}
   for(i in 0 until history.length())require(history.optJSONObject(i)!=null){"播放历史数据无效"}
   for(i in 0 until playlist.length())require(playlist.optJSONObject(i)!=null){"播放列表数据无效"}
   AlertDialog.Builder(this).setTitle("恢复自动备份")
    .setMessage("备份时间："+backup.optLong("created_at")+"\n将恢复收藏、历史、播放列表和搜索记录。建议确认后执行。")
    .setNegativeButton("取消",null)
    .setPositiveButton("恢复"){_,_->
     val favorites=mutableSetOf<String>()
     for(i in 0 until fav.length())favorites.add(fav.optString(i))
     prefs.edit().putStringSet("favorites",favorites)
      .putString("favorite_metadata_json",metadata.toString())
      .putString("movie_detail_cache_json",detailCache.toString())
      .putString("history_json",history.toString())
      .putString("playlist_json",playlist.toString())
      .putString("playlist_snapshots_json",snapshots.toString())
      .putString("active_playlist_snapshot_name",backup.optString("active_playlist_snapshot_name",""))
      .putString("search_terms",backup.optString("search_terms",""))
      .putString("last_uri",backup.optString("last_uri","")).apply()
     selectedPlaylistUris.clear()
     toast("自动备份恢复完成")
     showHistory()
    }.show()
  }.onFailure{toast("自动备份恢复失败："+(it.message ?: "未知错误"))}
 }
 private fun importUserBackup(){
  val intent=Intent(Intent.ACTION_OPEN_DOCUMENT).apply{
   addCategory(Intent.CATEGORY_OPENABLE);type="application/json"
  }
  startActivityForResult(intent,importBackupRequest)
 }
 private fun readUserBackup(uri:Uri){
  runCatching{
   val raw=contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use{reader->
    val out=StringBuilder();val buffer=CharArray(8192);var total=0
    while(true){val count=reader.read(buffer);if(count<0)break;total+=count
     if(total>5*1024*1024)throw IllegalArgumentException("备份文件超过 5 MB")
     out.append(buffer,0,count)
    };out.toString()
   } ?: throw IllegalStateException("无法读取备份文件")
   val backup=JSONObject(raw)
   require(backup.optString("format")=="tiangong-film-backup"){"不是天工影视备份文件"}
   require(backup.optInt("schema_version")==1){"暂不支持此备份版本"}
   val suppliedChecksum=backup.optString("sha256","")
   if(suppliedChecksum.isNotBlank()){
    val payload=JSONObject(backup.toString()).apply{remove("sha256")}
    val actual=java.security.MessageDigest.getInstance("SHA-256")
     .digest(payload.toString().toByteArray(Charsets.UTF_8))
     .joinToString(""){"%02x".format(it)}
    require(actual.equals(suppliedChecksum,true)){"备份校验失败，文件可能已损坏或被修改"}
   }
   val fav=backup.optJSONArray("favorites") ?: JSONArray()
   val favoriteMetadata=backup.optJSONObject("favorite_metadata") ?: JSONObject()
   val history=backup.optJSONArray("history_json") ?: JSONArray()
   val playlist=backup.optJSONArray("playlist_json") ?: JSONArray()
   val playlistSnapshots=backup.optJSONObject("playlist_snapshots") ?: JSONObject()
   require(playlistSnapshots.length()<=100){"独立播放列表数量超过 100"}
   require(fav.length()<=5000 && history.length()<=1000 && playlist.length()<=10000){"备份记录数量超出限制"}
   for(i in 0 until fav.length())require(fav.optString(i).length<=2048){"收藏记录格式无效"}
   for(i in 0 until history.length())require(history.optJSONObject(i)!=null){"播放历史格式无效"}
   for(i in 0 until playlist.length())require(playlist.optJSONObject(i)!=null){"播放列表格式无效"}
   AlertDialog.Builder(this)
    .setTitle("恢复天工影视数据")
    .setMessage("备份时间："+backup.optLong("created_at")+"\n将替换当前收藏、播放历史、播放列表和搜索历史。建议先导出当前数据备份。")
    .setNegativeButton("取消",null)
    .setPositiveButton("确认恢复"){_,_->
     val set=mutableSetOf<String>()
     for(i in 0 until fav.length())set.add(fav.optString(i))
     prefs.edit()
      .putStringSet("favorites",set)
      .putString("favorite_metadata_json",favoriteMetadata.toString())
      .putString("history_json",history.toString())
      .putString("playlist_json",playlist.toString())
      .putString("playlist_snapshots_json",playlistSnapshots.toString())
      .putString("active_playlist_snapshot_name",backup.optString("active_playlist_snapshot_name",""))
      .putString("search_terms",backup.optString("search_terms",""))
      .putString("last_uri",backup.optString("last_uri",""))
      .apply()
     toast("数据恢复完成")
     showHistory()
    }.show()
  }.onFailure{toast("备份文件无效或读取失败："+(it.message ?: "未知错误"))}
 }
 private fun playlistUriKey(raw:String):String{
  val uri=runCatching{Uri.parse(raw.trim())}.getOrNull() ?: return raw.trim()
  return runCatching{uri.buildUpon().encodedAuthority(uri.encodedAuthority?.lowercase()).fragment(null).build().toString()}.getOrDefault(raw.trim())
 }
 private fun removeDuplicatePlaylistItems(){
  val entries=try{JSONArray(prefs.getString("playlist_json","[]") ?: "[]")}catch(_:Exception){JSONArray()}
  val seen=HashSet<String>();val kept=JSONArray();var removed=0
  for(i in 0 until entries.length()){
   val item=entries.optJSONObject(i) ?: continue
   val key=playlistUriKey(item.optString("uri"))
   if(key.isBlank() || !seen.add(key)){removed++;continue}
   kept.put(item)
  }
  if(removed==0){toast("没有发现重复播放地址");return}
  AlertDialog.Builder(this).setMessage("发现 $removed 条重复地址。将保留每个地址的第一条记录及其检测状态。确定清理？").setNegativeButton("取消",null).setPositiveButton("清理"){_,_->prefs.edit().putString("playlist_json",kept.toString()).apply();showPlaylist();toast("已清理 $removed 条重复地址")}.show()
 }
 private fun mergePlaylistEntries(existing:JSONArray,incoming:JSONArray):Pair<JSONArray,Int>{
  val merged=JSONArray();val seen=HashSet<String>();var duplicates=0
  for(source in listOf(existing,incoming)){
   for(i in 0 until source.length()){
    val item=source.optJSONObject(i) ?: continue
    val key=playlistUriKey(item.optString("uri"))
    if(key.isBlank() || !seen.add(key)){duplicates++;continue}
    merged.put(JSONObject(item.toString()))
   }
  }
  return Pair(merged,duplicates)
 }
 private fun importPlaylist(uri:Uri){
  thread {
   try{
    val imported=JSONArray();var title="未命名视频";var lineCount=0;var byteCount=0
    contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use{reader->
     while(true){
      val lineRaw=reader.readLine() ?: break
      byteCount+=lineRaw.toByteArray(Charsets.UTF_8).size+1
      if(byteCount>5*1024*1024)throw IllegalArgumentException("播放列表超过 5 MB，已停止导入")
      lineCount++
      if(lineCount>20000)throw IllegalArgumentException("播放列表行数超过 20000，已停止导入")
      val line=lineRaw.trim();if(line.isBlank())continue
      if(line.startsWith("#EXTINF",true)){
       title=line.substringAfter(',',"未命名视频").trim().take(200).ifBlank{"未命名视频"}
       continue
      }
      if(line.startsWith("#"))continue
      val video=runCatching{Uri.parse(line)}.getOrNull() ?: continue
      if(video.scheme!="https" || video.host.isNullOrBlank())continue
      if(imported.length()>=10000)throw IllegalArgumentException("单个播放列表最多导入 10000 条视频")
      imported.put(JSONObject().put("title",title).put("uri",video.toString()))
      title="未命名视频"
     }
    } ?: throw IllegalStateException("无法读取播放列表文件")
    runOnUiThread{
     if(imported.length()==0){toast("没有找到有效的 HTTPS 视频地址");return@runOnUiThread}
     AlertDialog.Builder(this).setTitle("导入播放列表")
      .setItems(arrayOf("合并到当前列表","保存为新的独立列表")){_,choice->
       if(choice==0){
        val merged=mergePlaylistEntries(
         try{JSONArray(prefs.getString("playlist_json","[]") ?: "[]")}catch(_:Exception){JSONArray()},
         imported
        )
        prefs.edit().putString("playlist_json",merged.first.toString()).apply()
        toast("导入完成：合并后共 ${merged.first.length()} 条，跳过重复 ${merged.second} 条")
        showPlaylist()
       }else{
        val input=EditText(this).apply{hint="输入新列表名称"}
        AlertDialog.Builder(this).setTitle("保存独立播放列表").setView(input)
         .setNegativeButton("取消",null)
         .setPositiveButton("保存"){_,_->saveImportedPlaylistSnapshot(input.text.toString(),imported)}.show()
       }
      }.setNegativeButton("取消",null).show()
    }
   }catch(e:Exception){runOnUiThread{toast(e.message ?: "播放列表导入失败")}}
  }
 }
 private fun checkPlaylistLinks(startIndex:Int=0){
  val entries=try{JSONArray(prefs.getString("playlist_json","[]") ?: "[]")}catch(_:Exception){JSONArray()}
  if(entries.length()==0){toast("播放列表为空");return}
  val start=startIndex.coerceIn(0,entries.length())
  if(start>=entries.length()){toast("全部地址均已检测；如需复查，请重新导入列表");return}
  val end=minOf(start+50,entries.length())
  toast("开始检测第 ${start+1} 至 $end 条地址")
  thread {
   var responsive=0;var confirmedMissing=0;var uncertain=0;var skipped=0
   val checked=JSONArray()
   for(i in 0 until entries.length()){
    val item=entries.optJSONObject(i)?.let{JSONObject(it.toString())} ?: continue
    if(i<start || i>=end){checked.put(item);continue}
    val raw=item.optString("uri")
    var status="uncertain";var detail="暂无法判定"
    try{
     val uri=Uri.parse(raw)
     if(uri.scheme!="https" || uri.host.isNullOrBlank()){status="skipped";detail="非 HTTPS 地址"}
     if(status!="skipped"){
      val conn=(URL(raw).openConnection() as HttpURLConnection).apply{instanceFollowRedirects=true;connectTimeout=5000;readTimeout=5000;requestMethod="GET";setRequestProperty("Range","bytes=0-0");setRequestProperty("User-Agent","TianGongFilm/1.9")}
      try{
       val code=conn.responseCode
       val finalUrl=runCatching{conn.url}.getOrNull()
       when{
        finalUrl?.protocol!="https"->{status="uncertain";detail="重定向到非 HTTPS 地址"}
        code in 200..299 || code==206->{status="responsive";detail="服务器响应正常（HTTP $code）"}
        code==404 || code==410->{status="missing";detail="资源不存在（HTTP $code）"}
        code==401 || code==403 || code==429->{status="uncertain";detail="服务器限制探测（HTTP $code）"}
        code==416->{status="uncertain";detail="服务器不支持当前范围探测（HTTP 416）"}
        else->{status="uncertain";detail="服务器暂不可判定（HTTP $code）"}
       }
      }finally{
       runCatching{conn.inputStream?.close()}
       runCatching{conn.errorStream?.close()}
       conn.disconnect()
      }
     }
    }catch(e:Exception){status="uncertain";detail="网络错误或服务器拒绝探测"}
    item.put("check_status",status).put("check_detail",detail).put("check_time",System.currentTimeMillis())
    when(status){"responsive"->responsive++;"missing"->confirmedMissing++;"skipped"->skipped++;else->uncertain++}
    checked.put(item)
   }
   runOnUiThread{
    prefs.edit().putString("playlist_json",checked.toString()).apply()
    toast("本批完成：响应 $responsive 条，确认失效 $confirmedMissing 条，无法判定 $uncertain 条，跳过 $skipped 条")
    showPlaylist()
   }
  }
 }
 private fun removeConfirmedMissingPlaylistItems(){
  val entries=try{JSONArray(prefs.getString("playlist_json","[]") ?: "[]")}catch(_:Exception){JSONArray()}
  val kept=JSONArray();var removed=0
  for(i in 0 until entries.length()){val item=entries.optJSONObject(i) ?: continue;if(item.optString("check_status")=="missing")removed++ else kept.put(item)}
  if(removed==0){toast("没有确认失效的地址");return}
  AlertDialog.Builder(this).setMessage("将清理 $removed 条服务器明确返回 404/410 的地址。其他无法判定的地址会保留。确定继续？").setNegativeButton("取消",null).setPositiveButton("清理"){_,_->prefs.edit().putString("playlist_json",kept.toString()).apply();showPlaylist();toast("已清理 $removed 条确认失效地址")}.show()
 }
 private fun playlistSourceLabel(raw:String):String{
  val uri=runCatching{Uri.parse(raw)}.getOrNull()
  val host=uri?.host?.lowercase()?.removePrefix("www.")
  return host?.takeIf{it.isNotBlank()} ?: "本地或未知来源"
 }
 private fun exportPlaylist(){
  val entries=try{JSONArray(prefs.getString("playlist_json","[]") ?: "[]")}catch(_:Exception){JSONArray()}
  if(entries.length()==0){toast("播放列表为空");return}
  val intent=Intent(Intent.ACTION_CREATE_DOCUMENT).apply{
   addCategory(Intent.CATEGORY_OPENABLE);type="audio/x-mpegurl"
   putExtra(Intent.EXTRA_TITLE,"TianGongFilm-playlist.m3u")
  }
  startActivityForResult(intent,exportPlaylistRequest)
 }
 private fun writePlaylistExport(uri:Uri){
  runCatching{
   val entries=JSONArray(prefs.getString("playlist_json","[]") ?: "[]")
   val out=StringBuilder("#EXTM3U\n")
   var count=0
   for(i in 0 until entries.length()){
    val item=entries.optJSONObject(i) ?: continue
    val raw=item.optString("uri").trim()
    val parsed=runCatching{Uri.parse(raw)}.getOrNull() ?: continue
    if(parsed.scheme!="https" || parsed.host.isNullOrBlank())continue
    val title=item.optString("title","视频").replace('\r',' ').replace('\n',' ').replace(","," ")
    out.append("#EXTINF:-1,").append(title.ifBlank{"视频"}).append('\n')
    out.append(raw).append('\n')
    count++
   }
   require(count>0){"没有可导出的 HTTPS 播放地址"}
   contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use{it.write(out.toString())}
    ?: throw IllegalStateException("无法创建播放列表文件")
   toast("已导出 $count 条播放地址")
  }.onFailure{toast("播放列表导出失败："+(it.message ?: "未知错误"))}
 }
 private fun playlistSnapshots():JSONObject = try{JSONObject(prefs.getString("playlist_snapshots_json","{}") ?: "{}")}catch(_:Exception){JSONObject()}
 private fun savePlaylistSnapshot(){
  val current=try{JSONArray(prefs.getString("playlist_json","[]") ?: "[]")}catch(_:Exception){JSONArray()}
  if(current.length()==0){toast("当前播放列表为空，无法保存");return}
  val input=EditText(this).apply{hint="例如：动作片、收藏片单"}
  AlertDialog.Builder(this).setTitle("保存为独立播放列表").setView(input)
   .setNegativeButton("取消",null)
   .setPositiveButton("保存"){_,_->saveCurrentPlaylistSnapshot(input.text.toString(),current)}.show()
 }
 private fun saveImportedPlaylistSnapshot(rawName:String,imported:JSONArray){
  val name=rawName.trim().take(60);val snapshots=playlistSnapshots()
  when{
   name.isBlank()->toast("请输入列表名称")
   snapshots.length()>=100 && !snapshots.has(name)->toast("独立播放列表最多保存 100 个")
   snapshots.has(name)->toast("该名称已存在，请使用其他名称")
   else->{
    val unique=mergePlaylistEntries(JSONArray(),imported)
    snapshots.put(name,unique.first)
    prefs.edit().putString("playlist_snapshots_json",snapshots.toString()).apply()
    toast("已导入为独立列表：$name（${unique.first.length()} 条）")
    managePlaylistSnapshots()
   }
  }
 }
 private fun saveCurrentPlaylistSnapshot(rawName:String,current:JSONArray){
  val name=rawName.trim().take(60);val snapshots=playlistSnapshots()
  when{
   name.isBlank()->toast("请输入列表名称")
   !snapshots.has(name) && snapshots.length()>=100->toast("独立播放列表最多保存 100 个")
   snapshots.has(name)->AlertDialog.Builder(this).setMessage("已存在同名列表“$name”，是否覆盖？")
    .setNegativeButton("取消",null).setPositiveButton("覆盖"){_,_->
     snapshots.put(name,JSONArray(current.toString()))
     prefs.edit().putString("playlist_snapshots_json",snapshots.toString()).putString("active_playlist_snapshot_name",name).apply()
     toast("已保存独立列表：$name")
    }.show()
   else->{
    snapshots.put(name,JSONArray(current.toString()))
    prefs.edit().putString("playlist_snapshots_json",snapshots.toString()).putString("active_playlist_snapshot_name",name).apply()
    toast("已保存独立列表：$name")
   }
  }
 }
 private fun managePlaylistSnapshots(){
  val snapshots=playlistSnapshots()
  val names=(0 until snapshots.length()).mapNotNull{snapshots.names()?.optString(it)}
   .filter{it.isNotBlank()}.sorted()
  if(names.isEmpty()){toast("还没有保存独立播放列表");return}
  val labels=names.toTypedArray()
  AlertDialog.Builder(this).setTitle("选择要切换的播放列表")
   .setItems(labels){_,which->
    val name=names[which]
    val choices=arrayOf("切换到此列表","重命名","删除")
    AlertDialog.Builder(this).setTitle(name).setItems(choices){_,action->
     when(action){
      0->{
       val selected=snapshots.optJSONArray(name) ?: JSONArray()
       prefs.edit().putString("playlist_json",selected.toString()).putString("active_playlist_snapshot_name",name).apply()
       selectedPlaylistUris.clear()
       playlistFilter="all"
       showPlaylist()
       toast("已切换到：$name")
      }
      1->{
       val input=EditText(this).apply{setText(name);hint="新列表名称"}
       AlertDialog.Builder(this).setTitle("重命名播放列表").setView(input)
        .setNegativeButton("取消",null)
        .setPositiveButton("保存"){_,_->renamePlaylistSnapshot(name,input.text.toString(),snapshots)}.show()
      }
      2->AlertDialog.Builder(this).setMessage("确定删除独立列表“$name”？当前正在使用的播放列表不受影响。")
       .setNegativeButton("取消",null).setPositiveButton("删除"){_,_->
        snapshots.remove(name)
        val edit=prefs.edit().putString("playlist_snapshots_json",snapshots.toString())
        if(prefs.getString("active_playlist_snapshot_name","")==name)edit.remove("active_playlist_snapshot_name")
        edit.apply()
        toast("已删除独立列表：$name")
       }.show()
     }
    }.show()
   }.show()
 }
 private fun renamePlaylistSnapshot(oldName:String,rawName:String,snapshots:JSONObject){
  val renamed=rawName.trim().take(60)
  when{
   renamed.isBlank()->toast("名称不能为空")
   renamed!=oldName && snapshots.has(renamed)->toast("该名称已存在")
   else->{
    val data=snapshots.optJSONArray(oldName) ?: JSONArray()
    snapshots.remove(oldName);snapshots.put(renamed,data)
    val edit=prefs.edit().putString("playlist_snapshots_json",snapshots.toString())
    if(prefs.getString("active_playlist_snapshot_name","")==oldName)edit.putString("active_playlist_snapshot_name",renamed)
    edit.apply()
    toast("已重命名为：$renamed")
   }
  }
 }
 private fun showPlaylist(filter:String=""){
  results.removeAllViews()
  val entries=try{JSONArray(prefs.getString("playlist_json","[]") ?: "[]")}catch(_:Exception){JSONArray()}
  val activeSnapshot=prefs.getString("active_playlist_snapshot_name","") ?: ""
  if(activeSnapshot.isNotBlank()){
   val snapshots=playlistSnapshots()
   if(snapshots.has(activeSnapshot)){
    snapshots.put(activeSnapshot,JSONArray(entries.toString()))
    prefs.edit().putString("playlist_snapshots_json",snapshots.toString()).apply()
   }
  }
  results.addView(btn("导出播放列表（M3U）"){exportPlaylist()})
  results.addView(btn("保存为独立列表"){savePlaylistSnapshot()})
  results.addView(btn("切换/管理独立列表"){managePlaylistSnapshots()})
  results.addView(btn("搜索播放列表"){
   val input=EditText(this).apply{hint="输入影片名称或播放地址";setText(filter)}
   AlertDialog.Builder(this).setTitle("搜索播放列表").setView(input)
    .setNegativeButton("取消",null)
    .setPositiveButton("搜索"){_,_->showPlaylist(input.text.toString())}
    .setNeutralButton("显示全部"){_,_->showPlaylist("")}.show()
  })
  if(entries.length()==0){results.addView(text("暂无已导入的播放列表"));return}
  val responsiveCount=(0 until entries.length()).count{entries.optJSONObject(it)?.optString("check_status")=="responsive"}
  val missingCount=(0 until entries.length()).count{entries.optJSONObject(it)?.optString("check_status")=="missing"}
  val uncertainCount=(0 until entries.length()).count{entries.optJSONObject(it)?.optString("check_status")=="uncertain"}
  val uncheckedCount=(0 until entries.length()).count{(entries.optJSONObject(it)?.optLong("check_time",0L) ?: 0L)==0L}
  results.addView(text("已导入 ${entries.length()} 条 · 可响应 $responsiveCount · 确认失效 $missingCount · 未判定 $uncertainCount · 未检测 $uncheckedCount",13f))
  val duplicateCount=(0 until entries.length()).count{i->val key=playlistUriKey(entries.optJSONObject(i)?.optString("uri") ?: "");key.isNotBlank() && (0 until i).any{j->playlistUriKey(entries.optJSONObject(j)?.optString("uri") ?: "")==key}}
  if(duplicateCount>0)results.addView(btn("清理重复地址（$duplicateCount）"){removeDuplicatePlaylistItems()})
  results.addView(btn("检测下一批（最多 50 条）"){
   val next=(0 until entries.length()).firstOrNull{(entries.optJSONObject(it)?.optLong("check_time",0L) ?: 0L)==0L} ?: entries.length()
   checkPlaylistLinks(next)
  })
  results.addView(btn("从头重新检测（最多 50 条）"){checkPlaylistLinks(0)})
  val filters=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL}
  val filterOptions=listOf("all" to "全部","responsive" to "可响应","missing" to "失效","uncertain" to "未判定","unchecked" to "未检测")
  filterOptions.forEach{(key,label)->filters.addView(btn(label){playlistFilter=key;showPlaylist()},LinearLayout.LayoutParams(0,dp(44),1f))}
  results.addView(filters)
  val sortRow=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL}
  val sortOptions=listOf("default" to "原顺序","title" to "按名称","status" to "按状态")
  sortOptions.forEach{(key,label)->
   sortRow.addView(btn(if(playlistSort==key)"✓ $label" else label){playlistSort=key;showPlaylist(filter)},LinearLayout.LayoutParams(0,dp(44),1f))
  }
  results.addView(sortRow)
  val visibleItems=(0 until entries.length()).mapNotNull{entries.optJSONObject(it)}
   .filter{item->
    val status=item.optString("check_status","unchecked")
    val matchesFilter=when(playlistFilter){"all"->true;"unchecked"->item.optLong("check_time",0L)==0L;else->status==playlistFilter}
    val title=item.optString("title","视频");val raw=item.optString("uri")
    matchesFilter && (filter.isBlank() || title.contains(filter,true) || raw.contains(filter,true))
   }.let{items->when(playlistSort){
    "title"->items.sortedBy{it.optString("title","").lowercase()}
    "status"->items.sortedBy{it.optString("check_status","unchecked")}
    else->items
   }}
  val selectedCount=selectedPlaylistUris.size
  val batchRow=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL}
  batchRow.addView(btn("全选当前筛选项"){visibleItems.forEach{val uri=it.optString("uri");if(uri.isNotBlank())selectedPlaylistUris.add(uri)};showPlaylist(filter)},LinearLayout.LayoutParams(0,dp(44),1f))
  batchRow.addView(btn("清除选择（$selectedCount）"){selectedPlaylistUris.clear();showPlaylist(filter)},LinearLayout.LayoutParams(0,dp(44),1f))
  results.addView(batchRow)
  if(selectedCount>0){
   results.addView(btn("批量复制/移动（$selectedCount）"){showBatchPlaylistTransfer(filter)})
   results.addView(btn("批量删除（$selectedCount）"){confirmBatchPlaylistDelete(filter)})
  }
  if(missingCount>0)results.addView(btn("清理确认失效地址（$missingCount）"){removeConfirmedMissingPlaylistItems()})
  results.addView(btn("清空播放列表"){AlertDialog.Builder(this).setMessage("确定清空已导入列表？").setNegativeButton("取消",null).setPositiveButton("清空"){_,_->prefs.edit().remove("playlist_json").apply();showPlaylist()}.show()})
  for(item in visibleItems){
   val title=item.optString("title","视频");val raw=item.optString("uri")
   val status=item.optString("check_status","unchecked")
   val checkLabel=when(status){"responsive"->" · 可响应";"missing"->" · 确认失效";"uncertain"->" · 未能判定";"skipped"->" · 跳过";else->" · 未检测"}
   val line=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=android.view.Gravity.CENTER_VERTICAL}
   line.addView(btn("▶  "+title+checkLabel+" · "+playlistSourceLabel(raw)){runCatching{startPlayback(Uri.parse(raw),title)}.onFailure{toast("播放地址无法打开")}},LinearLayout.LayoutParams(0,dp(52),1f))
   line.addView(btn(if(selectedPlaylistUris.contains(raw))"✓ 已选" else "选择"){
    if(selectedPlaylistUris.contains(raw))selectedPlaylistUris.remove(raw) else selectedPlaylistUris.add(raw)
    showPlaylist(filter)
   })
   if(playlistSort=="default" && playlistFilter=="all" && filter.isBlank()){
    line.addView(btn("↑"){movePlaylistEntry(raw,-1,filter)})
    line.addView(btn("↓"){movePlaylistEntry(raw,1,filter)})
   }
   line.addView(btn("复制/移动"){showPlaylistTransfer(item,raw,filter)})
   line.addView(btn("删除"){removePlaylistEntry(raw,filter)})
   results.addView(line)
  }
 }
 private fun confirmBatchPlaylistDelete(filter:String){
  val selected=selectedPlaylistUris.toSet()
  if(selected.isEmpty()){toast("请先选择影片");return}
  AlertDialog.Builder(this).setTitle("批量删除影片")
   .setMessage("确定从当前播放列表删除选中的 ${selected.size} 条记录？此操作不会删除其他独立列表中的副本。")
   .setNegativeButton("取消",null)
   .setPositiveButton("删除"){_,_->
    val source=try{JSONArray(prefs.getString("playlist_json","[]") ?: "[]")}catch(_:Exception){JSONArray()}
    val updated=JSONArray();var removed=0
    for(i in 0 until source.length()){
     val item=source.optJSONObject(i) ?: continue
     if(selected.contains(item.optString("uri")))removed++ else updated.put(item)
    }
    prefs.edit().putString("playlist_json",updated.toString()).apply()
    selectedPlaylistUris.clear()
    showPlaylist(filter)
    toast("已删除 $removed 条记录")
   }.show()
 }
 private fun showBatchPlaylistTransfer(filter:String){
  val selected=selectedPlaylistUris.toSet()
  if(selected.isEmpty()){toast("请先选择影片");return}
  val snapshots=playlistSnapshots()
  val names=(0 until snapshots.length()).mapNotNull{snapshots.names()?.optString(it)}
   .filter{it.isNotBlank()}.sorted()
  if(names.isEmpty()){toast("请先保存或导入一个独立列表");return}
  AlertDialog.Builder(this).setTitle("批量复制/移动到哪个列表？")
   .setItems(names.toTypedArray()){_,which->
    val targetName=names[which]
    val target=snapshots.optJSONArray(targetName) ?: JSONArray()
    val source=try{JSONArray(prefs.getString("playlist_json","[]") ?: "[]")}catch(_:Exception){JSONArray()}
    val transfer=JSONArray()
    for(i in 0 until source.length()){
     val item=source.optJSONObject(i) ?: continue
     if(selected.contains(item.optString("uri")))transfer.put(JSONObject(item.toString()))
    }
    val merged=mergePlaylistEntries(target,transfer)
    val added=merged.first.length()-target.length()
    if(added<=0){toast("目标列表已包含所选影片");return@setItems}
    snapshots.put(targetName,merged.first)
    prefs.edit().putString("playlist_snapshots_json",snapshots.toString()).apply()
    AlertDialog.Builder(this).setMessage("已复制 $added 条到“$targetName”。是否同时从当前列表移除所选影片？")
     .setNegativeButton("仅复制"){_,_->
      selectedPlaylistUris.clear();showPlaylist(filter);toast("批量复制完成：$added 条")
     }
     .setPositiveButton("移动"){_,_->
      val updated=JSONArray()
      for(i in 0 until source.length()){
       val item=source.optJSONObject(i) ?: continue
       if(!selected.contains(item.optString("uri")))updated.put(item)
      }
      prefs.edit().putString("playlist_json",updated.toString()).apply()
      selectedPlaylistUris.clear();showPlaylist(filter);toast("批量移动完成：$added 条")
     }.show()
   }.show()
 }
 private fun showPlaylistTransfer(item:JSONObject,raw:String,filter:String){
  val snapshots=playlistSnapshots()
  val names=(0 until snapshots.length()).mapNotNull{snapshots.names()?.optString(it)}.filter{it.isNotBlank()}.sorted()
  if(names.isEmpty()){toast("请先保存或导入一个独立播放列表");return}
  AlertDialog.Builder(this).setTitle("复制/移动到哪个列表？").setItems(names.toTypedArray()){_,which->
   val targetName=names[which]
   val target= snapshots.optJSONArray(targetName) ?: JSONArray()
   val merged=mergePlaylistEntries(target,JSONArray().put(JSONObject(item.toString())))
   if(merged.second>0){toast("目标列表已存在该影片，没有重复添加");return@setItems}
   snapshots.put(targetName,merged.first)
   prefs.edit().putString("playlist_snapshots_json",snapshots.toString()).apply()
   AlertDialog.Builder(this).setMessage("已复制到“$targetName”。是否同时从当前列表移除？")
    .setNegativeButton("仅复制"){_,_->toast("已复制影片到：$targetName")}
    .setPositiveButton("移动"){_,_->
     removePlaylistEntry(raw,filter)
     toast("已移动影片到：$targetName")
    }.show()
  }.show()
 }
 private fun movePlaylistEntry(raw:String,delta:Int,filter:String){
  val source=try{JSONArray(prefs.getString("playlist_json","[]") ?: "[]")}catch(_:Exception){JSONArray()}
  val items=(0 until source.length()).mapNotNull{source.optJSONObject(it)?.let{obj->JSONObject(obj.toString())}}.toMutableList()
  val index=items.indexOfFirst{it.optString("uri")==raw}
  val target=index+delta
  if(index<0 || target !in items.indices)return
  val moving=items.removeAt(index)
  items.add(target,moving)
  val reordered=JSONArray()
  items.forEach{reordered.put(it)}
  prefs.edit().putString("playlist_json",reordered.toString()).apply()
  showPlaylist(filter)
 }
 private fun removePlaylistEntry(raw:String,filter:String){
  val entries=try{JSONArray(prefs.getString("playlist_json","[]") ?: "[]")}catch(_:Exception){JSONArray()}
  val updated=JSONArray()
  for(i in 0 until entries.length()){
   val item=entries.optJSONObject(i) ?: continue
   if(item.optString("uri")!=raw)updated.put(item)
  }
  prefs.edit().putString("playlist_json",updated.toString()).apply()
  showPlaylist(filter)
 }
 private fun resumeLastPlayback(){
  val raw=prefs.getString("last_uri","") ?: ""
  if(raw.isBlank()){toast("暂无上次播放记录");return}
  val history=try{JSONArray(prefs.getString("history_json","[]") ?: "[]")}catch(_:Exception){JSONArray()}
  var title="上次播放的视频"
  for(i in 0 until history.length()){
   val item=history.optJSONObject(i) ?: continue
   if(item.optString("uri")==raw){title=item.optString("title",title);break}
  }
  runCatching{startPlayback(Uri.parse(raw),title)}.onFailure{toast("上次播放地址无法打开，请重新选择视频")}
 }
 private fun showHistory(filter:String="",progressFilter:String="all",sortMode:String="recent"){
  results.removeAllViews()
  val history=try{JSONArray(prefs.getString("history_json","[]") ?: "[]")}catch(_:Exception){JSONArray()}
  val normalized=filter.trim()
  results.addView(btn("搜索播放历史"){
   val input=EditText(this).apply{hint="输入影片名称或播放地址";setText(normalized)}
   AlertDialog.Builder(this).setTitle("搜索播放历史").setView(input)
    .setNegativeButton("取消",null)
    .setPositiveButton("搜索"){_,_->showHistory(input.text.toString(),progressFilter,sortMode)}
    .setNeutralButton("显示全部"){_,_->showHistory("", "all", sortMode)}.show()
  })
  results.addView(btn("最近播放"){showHistory(normalized,"all","recent")})
  results.addView(btn("继续观看"){showHistory(normalized,"unfinished","progress")})
  results.addView(btn("按播放次数排序"){showHistory(normalized,progressFilter,"count")})
  results.addView(btn("按播放进度排序"){showHistory(normalized,progressFilter,"progress")})
  results.addView(btn("清空播放历史"){
   AlertDialog.Builder(this).setMessage("确定清空全部播放历史？").setNegativeButton("取消",null)
    .setPositiveButton("清空"){_,_->prefs.edit().putString("history_json","[]").remove("last_uri").apply();showHistory()}.show()
  })
  val filters=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL}
  filters.addView(btn(if(progressFilter=="all")"✓ 全部" else "全部"){showHistory(normalized,"all",sortMode)})
  filters.addView(btn(if(progressFilter=="unfinished")"✓ 未看完" else "未看完"){showHistory(normalized,"unfinished",sortMode)})
  filters.addView(btn(if(progressFilter=="finished")"✓ 已看完" else "已看完"){showHistory(normalized,"finished",sortMode)})
  results.addView(filters)
  val filtered=(0 until history.length()).mapNotNull{history.optJSONObject(it)}
   .filter{normalized.isBlank() || it.optString("title").contains(normalized,true) || it.optString("uri").contains(normalized,true)}
   .filter{
    val position=it.optLong("position_ms",0L).coerceAtLeast(0L)
    val duration=it.optLong("duration_ms",0L).coerceAtLeast(0L)
    when(progressFilter){
     "unfinished"->position>0L && (duration<=0L || position<duration*0.95)
     "finished"->duration>0L && position>=duration*0.95
     else->true
    }
   }.let{items->when(sortMode){
    "count"->items.sortedByDescending{it.optInt("play_count",0)}
    "progress"->items.sortedByDescending{item->
     val duration=item.optLong("duration_ms",0L)
     if(duration>0)(item.optLong("position_ms",0L).toDouble()/duration.toDouble()) else 0.0
    }
    else->items.sortedByDescending{it.optLong("last_played_at",0L)}
   }}
  if(filtered.isEmpty()){results.addView(text(if(history.length()==0)"暂无播放历史" else "没有匹配的播放记录"));return}
  results.addView(text("共 "+filtered.size+" 条匹配记录",12f))
  for(item in filtered){
   val title=item.optString("title","视频");val raw=item.optString("uri")
   val position=item.optLong("position_ms",0L).coerceAtLeast(0L)
   val duration=item.optLong("duration_ms",0L).coerceAtLeast(0L)
   val progress=if(duration>0) " · 已看 "+formatTime(position)+" / "+formatTime(duration) else if(position>0) " · 已看 "+formatTime(position) else " · 未播放"
   val plays=item.optInt("play_count",0)
   val playedAt=item.optLong("last_played_at",0L)
   val playedLabel=if(playedAt>0)java.text.SimpleDateFormat("MM-dd HH:mm",java.util.Locale.getDefault()).format(java.util.Date(playedAt)) else "时间未知"
   val line=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=android.view.Gravity.CENTER_VERTICAL}
   line.addView(btn("▶  "+title){runCatching{startPlayback(Uri.parse(raw),title)}.onFailure{toast("该播放地址已失效")}},LinearLayout.LayoutParams(0,dp(52),1f))
   line.addView(btn("填入地址"){url.setText(raw)})
   line.addView(btn("删除"){removeHistoryEntry(raw,normalized)})
   results.addView(line)
   results.addView(text("$progress · 播放 $plays 次 · $playedLabel",12f))
  }
 }
 private fun removeHistoryEntry(raw:String,filter:String){
  val history=try{JSONArray(prefs.getString("history_json","[]") ?: "[]")}catch(_:Exception){JSONArray()}
  val updated=JSONArray()
  for(i in 0 until history.length()){
   val item=history.optJSONObject(i) ?: continue
   if(item.optString("uri")!=raw)updated.put(item)
  }
  val edit=prefs.edit().putString("history_json",updated.toString())
  if(prefs.getString("last_uri","")==raw)edit.remove("last_uri")
  edit.apply()
  showHistory(filter)
 }
 private fun formatTime(ms:Long):String{val total=(ms/1000).coerceAtLeast(0);val h=total/3600;val m=(total%3600)/60;val s=total%60;return if(h>0)String.format("%d:%02d:%02d",h,m,s) else String.format("%02d:%02d",m,s)}
 private fun toast(s:String)=Toast.makeText(this,s,Toast.LENGTH_SHORT).show()
}
