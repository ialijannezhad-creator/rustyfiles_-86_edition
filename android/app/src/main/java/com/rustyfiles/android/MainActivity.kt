package com.rustyfiles.android

import android.content.Intent
import android.os.Bundle
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import java.text.DateFormat
import java.util.Date

private val Ink=Color(0xFF101114)
private val Panel=Color(0xFF1A1C21)
private val Panel2=Color(0xFF24272E)
private val Accent=Color(0xFFFF7628)
private val Muted=Color(0xFF9BA1AC)
private val Selected=Color(0xFF3A2A21)
private data class TabState(val id:Int,val title:String,val folder:DocumentFile?)
private enum class SortMode { NAME,SIZE,MODIFIED,TYPE }

class MainActivity:ComponentActivity(){
    private var folderCallback:((DocumentFile?)->Unit)?=null
    private val folderPicker=registerForActivityResult(ActivityResultContracts.OpenDocumentTree()){uri->
        if(uri!=null){
            try{
                contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }catch(_:SecurityException){}
        }
        folderCallback?.invoke(uri?.let{DocumentFile.fromTreeUri(this,it)})
        folderCallback=null
    }
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        setContent{
            var tabs by remember{mutableStateOf(listOf(TabState(1,"Home",null)))}
            var active by remember{mutableIntStateOf(1)}
            var nextId by remember{mutableIntStateOf(2)}
            var root by remember{mutableStateOf<DocumentFile?>(null)}
            var current by remember{mutableStateOf<DocumentFile?>(null)}
            var entries by remember{mutableStateOf<List<DocumentFile>>(emptyList())}
            var selected by remember{mutableStateOf(setOf<String>())}
            var query by remember{mutableStateOf("")}
            var sort by remember{mutableStateOf(SortMode.NAME)}
            var descending by remember{mutableStateOf(false)}
            var menu by remember{mutableStateOf(false)}
            var sortDialog by remember{mutableStateOf(false)}
            var settingsDialog by remember{mutableStateOf(false)}
            var newFolderDialog by remember{mutableStateOf(false)}
            var newFolderName by remember{mutableStateOf("")}
            var renameTarget by remember{mutableStateOf<DocumentFile?>(null)}
            var renameName by remember{mutableStateOf("")}
            var deleteTargets by remember{mutableStateOf<List<DocumentFile>>(emptyList())}
            var message by remember{mutableStateOf("")}
            var messageDialog by remember{mutableStateOf(false)}
            var progress by remember{mutableStateOf<FileTransferEngine.Progress?>(null)}
            var transferTask by remember{mutableStateOf<FileTransferEngine.TransferTask?>(null)}
            var transferRunning by remember{mutableStateOf(false)}
            var progressDialog by remember{mutableStateOf(false)}
            var sidebar by remember{mutableStateOf(true)}
            var bookmarksDialog by remember{mutableStateOf(false)}
            var bookmarkUris by remember{mutableStateOf(getSharedPreferences("rustyfiles_navigation", MODE_PRIVATE).getStringSet("bookmarks", emptySet())?.toList() ?: emptyList())}

            fun refresh(target:DocumentFile?=current){
                current=target
                entries=target?.listFiles()?.toList()?:emptyList()
                selected=emptySet()
                tabs=tabs.map{if(it.id==active)it.copy(title=target?.name?:"Home",folder=target)else it}
            }
            fun navigate(target:DocumentFile?){refresh(target);query=""}
            fun addBookmark(){
                val uri=root?.uri?.toString()
                if(uri==null){message="Open a folder first.";messageDialog=true;return}
                if(uri !in bookmarkUris){bookmarkUris=bookmarkUris+uri;getSharedPreferences("rustyfiles_navigation", MODE_PRIVATE).edit().putStringSet("bookmarks",bookmarkUris.toSet()).apply()}
                message="Folder bookmarked.";messageDialog=true
            }
            fun removeBookmark(uri:String){
                bookmarkUris=bookmarkUris.filterNot{it==uri}
                getSharedPreferences("rustyfiles_navigation", MODE_PRIVATE).edit().putStringSet("bookmarks",bookmarkUris.toSet()).apply()
            }
            fun pickFolder(done:(DocumentFile?)->Unit){folderCallback=done;folderPicker.launch(null)}
            fun addTab(){val id=nextId;nextId++;tabs=tabs+TabState(id,current?.name?:"Home",current);active=id}
            fun chosen()=entries.filter{selected.contains(it.uri.toString())}
            fun openFile(file:DocumentFile){
                try{
                    val type=contentResolver.getType(file.uri)?:"*/*"
                    val intent=Intent(Intent.ACTION_VIEW).setDataAndType(file.uri,type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    startActivity(Intent.createChooser(intent,"Open with"))
                }catch(_:Exception){message="No compatible application found.";messageDialog=true}
            }
            val visible=remember(entries,query,sort,descending){
                val filtered=entries.filter{it.name.orEmpty().contains(query,true)}
                val ordered=when(sort){
                    SortMode.NAME->filtered.sortedWith(compareBy<DocumentFile>{!it.isDirectory}.thenBy{it.name.orEmpty().lowercase()})
                    SortMode.SIZE->filtered.sortedBy{it.length()}
                    SortMode.MODIFIED->filtered.sortedBy{it.lastModified()}
                    SortMode.TYPE->filtered.sortedBy{it.name.orEmpty().substringAfterLast('.', "").lowercase()}
                }
                if(descending)ordered.reversed()else ordered
            }
            fun transfer(move:Boolean){
                val sources=chosen()
                if(sources.isEmpty())return
                pickFolder{destination->
                    if(destination!=null){
                        progressDialog=true;transferRunning=true;progress=null
                        val onProgress:(FileTransferEngine.Progress)->Unit={progress=it}
                        val onFinish:(FileTransferEngine.Result)->Unit={result->
                            transferRunning=false;transferTask=null
                            message=(if(result.cancelled)"Cancelled. "else"Completed. ")+result.completed+" file(s)."
                            if(result.failed.isNotEmpty())message+="\n"+result.failed.joinToString("\n")
                            refresh()
                        }
                        transferTask=if(move)FileTransferEngine.move(contentResolver,sources,destination,onProgress,onFinish)
                            else FileTransferEngine.copy(contentResolver,sources,destination,onProgress,onFinish)
                    }
                }
            }

            MaterialTheme(colorScheme=darkColorScheme(background=Ink,surface=Panel,surfaceVariant=Panel2,primary=Accent,secondary=Accent,onBackground=Color.White,onSurface=Color.White)){
                Column(Modifier.fillMaxSize().background(Ink)){
                    Row(Modifier.fillMaxWidth().background(Panel).padding(start=14.dp,end=5.dp,top=7.dp,bottom=7.dp),verticalAlignment=Alignment.CenterVertically){
                        Icon(Icons.Default.FolderOpen,null,tint=Accent,modifier=Modifier.size(25.dp))
                        Spacer(Modifier.width(9.dp))
                        Text("rustyfiles",fontWeight=FontWeight.Bold,style=MaterialTheme.typography.titleLarge)
                        Text("  ANDROID",color=Muted,style=MaterialTheme.typography.labelSmall)
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick={addTab()}){Icon(Icons.Default.Add,"New tab",tint=Accent)}
                        Box{
                            IconButton(onClick={menu=true}){Icon(Icons.Default.MoreVert,"Menu")}
                            DropdownMenu(expanded=menu,onDismissRequest={menu=false}){
                                DropdownMenuItem(text={Text("Open folder…")},onClick={menu=false;pickFolder{if(it!=null){root=it;navigate(it)}}})
                                DropdownMenuItem(text={Text("New tab")},onClick={menu=false;addTab()})
                                DropdownMenuItem(text={Text("Bookmark current folder")},onClick={menu=false;addBookmark()})
                                DropdownMenuItem(text={Text("Bookmarks")},onClick={menu=false;bookmarksDialog=true})
                                DropdownMenuItem(text={Text("Select all")},onClick={menu=false;selected=visible.map{it.uri.toString()}.toSet()})
                                DropdownMenuItem(text={Text("Invert selection")},onClick={menu=false;selected=visible.map{it.uri.toString()}.filterNot{selected.contains(it)}.toSet()})
                                DropdownMenuItem(text={Text("Sort and view")},onClick={menu=false;sortDialog=true})
                                DropdownMenuItem(text={Text(if(sidebar)"Hide places"else"Show places")},onClick={menu=false;sidebar=!sidebar})
                                DropdownMenuItem(text={Text("Settings")},onClick={menu=false;settingsDialog=true})
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth().background(Panel2).horizontalScroll(rememberScrollState()).padding(horizontal=7.dp,vertical=4.dp),verticalAlignment=Alignment.CenterVertically){
                        tabs.forEach{tab->
                            Row(Modifier.padding(end=5.dp).background(if(tab.id==active)Panel else Color.Transparent,RoundedCornerShape(8.dp))
                                .clickable{active=tab.id;navigate(tab.folder)}.padding(horizontal=11.dp,vertical=9.dp),verticalAlignment=Alignment.CenterVertically){
                                Text(tab.title,color=if(tab.id==active)Color.White else Muted,style=MaterialTheme.typography.labelLarge)
                            }
                        }
                        IconButton(onClick={addTab()},modifier=Modifier.size(34.dp)){Icon(Icons.Default.Add,"New tab",tint=Accent)}
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically){
                        Icon(Icons.Default.Search,null,tint=Muted)
                        Spacer(Modifier.width(7.dp))
                        OutlinedTextField(value=query,onValueChange={query=it},modifier=Modifier.weight(1f).heightIn(min=48.dp),
                            placeholder={Text("Search in this folder…",color=Muted)},singleLine=true,shape=RoundedCornerShape(12.dp),
                            colors=OutlinedTextFieldDefaults.colors(focusedBorderColor=Accent,unfocusedBorderColor=Panel2,focusedContainerColor=Panel,unfocusedContainerColor=Panel))
                        IconButton(onClick={sortDialog=true}){Icon(Icons.Default.Sort,"Sort",tint=Muted)}
                    }
                    Row(Modifier.fillMaxWidth().padding(start=11.dp,end=12.dp,bottom=7.dp),verticalAlignment=Alignment.CenterVertically){
                        IconButton(onClick={navigate(root)},enabled=current!=null&&current!=root){Icon(Icons.Default.Home,"Home")}
                        Text(current?.name?:"Choose a folder",fontWeight=FontWeight.SemiBold,modifier=Modifier.weight(1f),maxLines=1)
                        Text(visible.size.toString()+" items",color=Muted,style=MaterialTheme.typography.labelSmall)
                        IconButton(onClick={refresh()}){Icon(Icons.Default.Refresh,"Refresh",tint=Muted)}
                    }
                    Row(Modifier.weight(1f).fillMaxWidth()){
                        if(sidebar)Column(Modifier.width(62.dp).fillMaxHeight().background(Panel).padding(vertical=7.dp),horizontalAlignment=Alignment.CenterHorizontally){
                            SideIcon(Icons.Default.Home,"Home"){navigate(root)}
                            SideIcon(Icons.Default.FolderOpen,"Open"){pickFolder{if(it!=null){root=it;navigate(it)}}}
                            SideIcon(Icons.Default.Star,"Bookmarks"){bookmarksDialog=true}
                            SideIcon(Icons.Default.History,"Recent"){message="Recent-file indexing is not implemented yet.";messageDialog=true}
                            SideIcon(Icons.Default.Settings,"Settings"){settingsDialog=true}
                        }
                        Column(Modifier.weight(1f).fillMaxHeight().padding(horizontal=9.dp)){
                            if(current==null){
                                Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.Center,horizontalAlignment=Alignment.CenterHorizontally){
                                    Icon(Icons.Default.FolderOpen,null,tint=Accent,modifier=Modifier.size(58.dp))
                                    Text("Welcome to RustyFiles",fontWeight=FontWeight.Bold,style=MaterialTheme.typography.titleLarge)
                                    Text("Choose a folder to start browsing",color=Muted)
                                    Spacer(Modifier.height(15.dp))
                                    Button(onClick={pickFolder{if(it!=null){root=it;navigate(it)}}},colors=ButtonDefaults.buttonColors(containerColor=Accent)){Text("Open folder")}
                                }
                            }else if(visible.isEmpty()){
                                Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.Center,horizontalAlignment=Alignment.CenterHorizontally){
                                    Icon(Icons.Default.FolderOff,null,tint=Muted,modifier=Modifier.size(43.dp))
                                    Text(if(query.isBlank())"This folder is empty"else"No matching files",color=Muted)
                                }
                            }else LazyColumn(contentPadding=PaddingValues(bottom=10.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                                items(visible,key={it.uri.toString()}){file->
                                    val key=file.uri.toString()
                                    val checked=selected.contains(key)
                                    Row(Modifier.fillMaxWidth().background(if(checked)Selected else Panel,RoundedCornerShape(10.dp))
                                        .clickable{
                                            if(selected.isNotEmpty())selected=if(checked)selected-key else selected+key
                                            else if(file.isDirectory)navigate(file)else openFile(file)
                                        }.padding(horizontal=8.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically){
                                        IconButton(onClick={selected=if(checked)selected-key else selected+key},modifier=Modifier.size(35.dp)){
                                            Icon(if(checked)Icons.Default.CheckCircle else if(file.isDirectory)Icons.Default.Folder else Icons.Default.InsertDriveFile,
                                                null,tint=if(checked||file.isDirectory)Accent else Muted)
                                        }
                                        Column(Modifier.weight(1f).padding(start=5.dp)){
                                            Text(file.name?:"Unnamed",maxLines=1,fontWeight=if(checked)FontWeight.SemiBold else FontWeight.Normal)
                                            Text(if(file.isDirectory)"Folder"else formatSize(file.length())+" • "+file.name.orEmpty().substringAfterLast('.', "FILE").uppercase(),
                                                color=Muted,style=MaterialTheme.typography.labelSmall,maxLines=1)
                                        }
                                        var itemMenu by remember{mutableStateOf(false)}
                                        Box{
                                            IconButton(onClick={selected=setOf(key);itemMenu=true},modifier=Modifier.size(35.dp)){Icon(Icons.Default.MoreVert,"File actions",tint=Muted)}
                                            DropdownMenu(expanded=itemMenu,onDismissRequest={itemMenu=false}){
                                                DropdownMenuItem(text={Text("Open")},onClick={itemMenu=false;if(file.isDirectory)navigate(file)else openFile(file)})
                                                DropdownMenuItem(text={Text("Rename")},onClick={itemMenu=false;renameTarget=file;renameName=file.name.orEmpty()})
                                                DropdownMenuItem(text={Text("Properties")},onClick={
                                                    itemMenu=false
                                                    message=(file.name?:"Item")+"\n"+(if(file.isDirectory)"Folder"else"File")+"\nSize: "+formatSize(file.length())+
                                                        "\nModified: "+DateFormat.getDateTimeInstance().format(Date(file.lastModified()))+"\n"+file.uri
                                                    messageDialog=true
                                                })
                                                DropdownMenuItem(text={Text("Delete")},onClick={itemMenu=false;deleteTargets=listOf(file)})
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth().background(Panel).navigationBarsPadding().padding(horizontal=3.dp,vertical=6.dp),
                        horizontalArrangement=Arrangement.SpaceEvenly,verticalAlignment=Alignment.CenterVertically){
                        ActionIcon("Copy",Icons.Default.ContentCopy,selected.isNotEmpty()){transfer(false)}
                        ActionIcon("Move",Icons.Default.DriveFileMove,selected.isNotEmpty()){transfer(true)}
                        ActionIcon("Rename",Icons.Default.Edit,selected.size==1){chosen().firstOrNull()?.let{renameTarget=it;renameName=it.name.orEmpty()}}
                        ActionIcon("Delete",Icons.Default.Delete,selected.isNotEmpty()){deleteTargets=chosen()}
                        ActionIcon("New folder",Icons.Default.CreateNewFolder,current?.canWrite()==true){newFolderDialog=true}
                        ActionIcon("More",Icons.Default.MoreHoriz,true){menu=true}
                    }
                }

                if(newFolderDialog)AlertDialog(onDismissRequest={newFolderDialog=false},title={Text("New folder")},
                    text={OutlinedTextField(value=newFolderName,onValueChange={newFolderName=it},label={Text("Folder name")},singleLine=true)},
                    confirmButton={TextButton(onClick={val n=newFolderName.trim();if(n.isNotEmpty())current?.createDirectory(n);newFolderName="";newFolderDialog=false;refresh()}){Text("Create")}},
                    dismissButton={TextButton(onClick={newFolderDialog=false}){Text("Cancel")}})
                renameTarget?.let{target->AlertDialog(onDismissRequest={renameTarget=null},title={Text("Rename")},
                    text={OutlinedTextField(value=renameName,onValueChange={renameName=it},singleLine=true)},
                    confirmButton={TextButton(onClick={val n=renameName.trim();if(n.isNotEmpty())target.renameTo(n);renameTarget=null;refresh()}){Text("Rename")}},
                    dismissButton={TextButton(onClick={renameTarget=null}){Text("Cancel")}})}
                if(deleteTargets.isNotEmpty())AlertDialog(onDismissRequest={deleteTargets=emptyList()},title={Text("Delete "+deleteTargets.size+" item(s)?")},
                    text={Text("This action uses the Android storage provider and may not be undoable.")},
                    confirmButton={TextButton(onClick={deleteTargets.forEach{it.delete()};deleteTargets=emptyList();refresh()}){Text("Delete",color=Color(0xFFFF7777))}},
                    dismissButton={TextButton(onClick={deleteTargets=emptyList()}){Text("Cancel")}})
                if(bookmarksDialog)AlertDialog(onDismissRequest={bookmarksDialog=false},title={Text("Bookmarks")},text={
                    if(bookmarkUris.isEmpty()) Text("No bookmarks yet. Open a folder, then choose Bookmark current folder from the menu.")
                    else Column(Modifier.heightIn(max=360.dp)){
                        bookmarkUris.forEach{saved->
                            val savedFile=remember(saved){try{DocumentFile.fromTreeUri(this@MainActivity,Uri.parse(saved))}catch(_:Exception){null}}
                            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                                Text(savedFile?.name?:"Saved folder",modifier=Modifier.weight(1f).clickable{
                                    if(savedFile!=null){root=savedFile;navigate(savedFile);bookmarksDialog=false}
                                    else{message="This bookmark is no longer accessible. Re-select the folder to restore access.";messageDialog=true}
                                }.padding(vertical=10.dp),maxLines=1)
                                IconButton(onClick={removeBookmark(saved)}){Icon(Icons.Default.Delete,"Remove bookmark",tint=Muted)}
                            }
                        }
                    }
                },confirmButton={TextButton(onClick={bookmarksDialog=false}){Text("Close")}})
                if(sortDialog)AlertDialog(onDismissRequest={sortDialog=false},title={Text("Sort and view")},text={
                    Column{
                        SortMode.values().forEach{m->Row(Modifier.fillMaxWidth().clickable{sort=m}.padding(vertical=4.dp),verticalAlignment=Alignment.CenterVertically){
                            RadioButton(selected=sort==m,onClick={sort=m})
                            Text(when(m){SortMode.NAME->"Name";SortMode.SIZE->"Size";SortMode.MODIFIED->"Modified";SortMode.TYPE->"File type"})
                        }}
                        Row(verticalAlignment=Alignment.CenterVertically){Switch(checked=descending,onCheckedChange={descending=it});Spacer(Modifier.width(8.dp));Text("Descending")}
                    }
                },confirmButton={TextButton(onClick={sortDialog=false}){Text("Done")}})
                if(settingsDialog)AlertDialog(onDismissRequest={settingsDialog=false},title={Text("RustyFiles settings")},
                    text={Text("Storage access\nAndroid uses the system Storage Access Framework. You choose which folders RustyFiles can access.\n\nAppearance\nGraphite dark theme with RustyFiles orange accent.\n\nAdditional desktop settings are being ported.")},
                    confirmButton={TextButton(onClick={settingsDialog=false}){Text("Close")}})
                if(messageDialog)AlertDialog(onDismissRequest={messageDialog=false},title={Text("RustyFiles")},text={Text(message)},
                    confirmButton={TextButton(onClick={messageDialog=false}){Text("OK")}})
                if(progressDialog)AlertDialog(onDismissRequest={if(!transferRunning)progressDialog=false},title={Text(if(transferRunning)"Transferring files"else"Transfer result")},
                    text={Column{
                        if(transferRunning){
                            Text(progress?.fileName?:"Preparing…",maxLines=1)
                            Spacer(Modifier.height(10.dp))
                            LinearProgressIndicator(progress={progress?.fraction?:0f},modifier=Modifier.fillMaxWidth(),color=Accent)
                            Spacer(Modifier.height(7.dp))
                            Text(progress?.let{formatSize(it.bytesCopied)+" / "+formatSize(it.totalBytes)+" • "+formatSize(it.bytesPerSecond)+"/s"}?:"Starting…",color=Muted)
                        }else Text(message)
                    }},
                    confirmButton={if(transferRunning)TextButton(onClick={transferTask?.cancel()}){Text("Cancel")}else TextButton(onClick={progressDialog=false}){Text("OK")}})
            }
        }
    }
}

@Composable private fun SideIcon(icon:androidx.compose.ui.graphics.vector.ImageVector,label:String,onClick:()->Unit){
    IconButton(onClick=onClick,modifier=Modifier.padding(vertical=2.dp)){Icon(icon,label,tint=Muted)}
}
@Composable private fun ActionIcon(label:String,icon:androidx.compose.ui.graphics.vector.ImageVector,enabled:Boolean,onClick:()->Unit){
    Column(horizontalAlignment=Alignment.CenterHorizontally,modifier=Modifier.clickable(enabled=enabled,onClick=onClick).padding(horizontal=4.dp,vertical=3.dp)){
        Icon(icon,null,tint=if(enabled)Accent else Muted.copy(alpha=.35f),modifier=Modifier.size(21.dp))
        Text(label,color=if(enabled)Muted else Muted.copy(alpha=.35f),style=MaterialTheme.typography.labelSmall,maxLines=1)
    }
}
private fun formatSize(bytes:Long):String=when{
    bytes<1024->bytes.toString()+" B"
    bytes<1024L*1024L->(bytes/1024).toString()+" KB"
    bytes<1024L*1024L*1024L->(bytes/(1024L*1024L)).toString()+" MB"
    else->String.format("%.2f GB",bytes/(1024.0*1024.0*1024.0))
}
