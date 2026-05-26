package com.example

import android.Manifest
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.ui.theme.MyApplicationTheme
import com.example.util.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                MainAppScreen()
            }
        }
    }
}

// Custom Retro-style Code editor Palette
val EditorBackground = Color(0xFF0F111A)
val EditorCardBackground = Color(0xFF1E2030)
val EditorBorderColor = Color(0xFF2E3047)
val TerminalGreen = Color(0xFF00FF88)
val ElectricBlue = Color(0xFF3870FF)
val ActivePillColor = Color(0xFF4F82FF)
val HighContrastYellow = Color(0xFFFFCC00)
val CrimsonAlert = Color(0xFFFF3366)
val VintageConsoleBg = Color(0xFF0A0A0F)

enum class AppTab {
    WORKSPACE,
    SEARCH_REPLACE,
    CODE_EDITOR,
    PHP_SERVER,
    AI_ASSISTANT
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainAppScreen() {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val clipboardManager = LocalClipboardManager.current

    // Navigation and Permissions
    var currentTab by remember { mutableStateOf(AppTab.WORKSPACE) }
    var hasLegacyStoragePermission by remember { mutableStateOf(false) }

    // Unified Workspace states (Sandbox vs external TreeUri)
    var externalTreeUri by remember { mutableStateOf<Uri?>(null) }
    var currentSubFolder by remember { mutableStateOf("") } // tracks active browsing context folder
    var activeFilesList by remember { mutableStateOf<List<FileItem>>(emptyList()) }
    var showLoadingIndicator by remember { mutableStateOf(false) }

    // Editor file metadata
    var activeFileRelativePath by remember { mutableStateOf<String?>(null) }
    var activeFileExternalUri by remember { mutableStateOf<String?>(null) }
    var activeFileContent by remember { mutableStateOf("") }
    var originalFileContent by remember { mutableStateOf("") }
    var showEditorAlertDiscard by remember { mutableStateOf(false) }

    // Global Search / Replace States
    var searchQuery by remember { mutableStateOf("") }
    var replaceQuery by remember { mutableStateOf("") }
    var isCaseSensitive by remember { mutableStateOf(false) }
    var searchResults by remember { mutableStateOf<List<SearchResult>>(emptyList()) }
    var showReplaceConfirmationDialog by remember { mutableStateOf(false) }

    // File Creation Dialog
    var showCreateFileDialog by remember { mutableStateOf(false) }
    var newFileNameInput by remember { mutableStateOf("") }

    // Simulated PHP Server & MySQL database States
    var isServerRunning by remember { mutableStateOf(false) }
    var mySqlExecutorQuery by remember { mutableStateOf("SELECT * FROM users;") }
    var mySqlConsoleResult by remember { mutableStateOf<SQLQueryResult?>(null) }
    var activeSelectedPhpToExecute by remember { mutableStateOf<FileItem?>(null) }
    var phpOutputTerminalState by remember { mutableStateOf("Ready to start PHP mock processes.") }

    // Code Advisor AI states
    var aiQueryInput by remember { mutableStateOf("") }
    var aiResultText by remember { mutableStateOf("") }
    var aiIsLoading by remember { mutableStateOf(false) }

    // Permission launcher for devices < Android 11
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        hasLegacyStoragePermission = perms.values.all { it }
    }

    // Launch SAF (Storage Access Framework) Folder selector
    val safFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            // Persist access permissions
            try {
                val takeFlags = IntentConstantsUtils.getTakePersistableUriPermissionFlags()
                context.contentResolver.takePersistableUriPermission(uri, takeFlags)
            } catch (e: Exception) {}

            externalTreeUri = uri
            WorkspaceManager.currentExternalTreeUri = uri
            currentSubFolder = ""
            Toast.makeText(context, "Successfully opened phone storage folder: ${uri.lastPathSegment}", Toast.LENGTH_LONG).show()
        }
    }

    // Initialize/Refresh file listing
    val refreshFiles = {
        coroutineScope.launch(Dispatchers.IO) {
            val list = WorkspaceManager.listWorkspaceDir(context, currentSubFolder, externalTreeUri)
            withContext(Dispatchers.Main) {
                activeFilesList = list
            }
        }
    }

    LaunchedEffect(currentSubFolder, externalTreeUri) {
        refreshFiles()
    }

    // Request permissions dynamically on startup for classic files
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                )
            )
        } else {
            hasLegacyStoragePermission = true
        }
        // Warm up SQL
        PHPSimulatorUtil.getDBInstance(context)
    }

    // Zip archive import launcher
    val zipPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            showLoadingIndicator = true
            coroutineScope.launch(Dispatchers.IO) {
                val success = WorkspaceManager.unpackZip(context, uri)
                withContext(Dispatchers.Main) {
                    showLoadingIndicator = false
                    if (success) {
                        externalTreeUri = null
                        WorkspaceManager.currentExternalTreeUri = null
                        currentSubFolder = ""
                        refreshFiles()
                        Toast.makeText(context, "ZIP code database loaded successfully into local workspace memory!", Toast.LENGTH_LONG).show()
                    } else {
                        Toast.makeText(context, "Unpacking failed.", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(EditorBackground),
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = EditorBackground,
                    titleContentColor = Color.White
                ),
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .background(
                                    Brush.linearGradient(
                                        colors = listOf(ElectricBlue, TerminalGreen)
                                    ),
                                    shape = RoundedCornerShape(10.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Terminal,
                                contentDescription = "Logo",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "OSM Manager Code Pro",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = if (externalTreeUri != null) "Workspace: System Directory File Tree" else "Workspace: Offline Sandboxed Project Environment",
                                fontSize = 11.sp,
                                color = if (externalTreeUri != null) TerminalGreen else Color.LightGray
                            )
                        }
                    }
                },
                actions = {
                    // System selection picker
                    Button(
                        onClick = {
                            safFolderLauncher.launch(null)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = EditorCardBackground),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.padding(end = 8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(imageVector = Icons.Default.FolderOpen, contentDescription = null, tint = TerminalGreen, modifier = Modifier.size(16.dp))
                            Text("Open Folder", fontSize = 12.sp, color = Color.White)
                        }
                    }

                    if (externalTreeUri == null) {
                        IconButton(onClick = { zipPickerLauncher.launch("application/zip") }) {
                            Icon(imageVector = Icons.Default.FileUpload, contentDescription = "Import ZIP", tint = Color.White)
                        }
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar(
                containerColor = EditorBackground,
                tonalElevation = 8.dp,
                windowInsets = WindowInsets.navigationBars
            ) {
                NavigationBarItem(
                    selected = currentTab == AppTab.WORKSPACE,
                    onClick = { currentTab = AppTab.WORKSPACE },
                    icon = { Icon(imageVector = Icons.Default.Folder, contentDescription = "Explorer") },
                    label = { Text("Explorer", fontSize = 10.sp) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Color.White,
                        selectedTextColor = Color.White,
                        unselectedIconColor = Color.Gray,
                        unselectedTextColor = Color.Gray,
                        indicatorColor = ActivePillColor
                    )
                )
                NavigationBarItem(
                    selected = currentTab == AppTab.SEARCH_REPLACE,
                    onClick = { currentTab = AppTab.SEARCH_REPLACE },
                    icon = { Icon(imageVector = Icons.Default.Search, contentDescription = "Global Find & Replace") },
                    label = { Text("Replace", fontSize = 10.sp) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Color.White,
                        selectedTextColor = Color.White,
                        unselectedIconColor = Color.Gray,
                        unselectedTextColor = Color.Gray,
                        indicatorColor = ActivePillColor
                    )
                )
                NavigationBarItem(
                    selected = currentTab == AppTab.CODE_EDITOR,
                    onClick = { currentTab = AppTab.CODE_EDITOR },
                    icon = {
                        BadgedBox(badge = {
                            if (activeFileRelativePath != null && activeFileContent != originalFileContent) {
                                Badge(containerColor = HighContrastYellow)
                            }
                        }) {
                            Icon(imageVector = Icons.Default.Code, contentDescription = "Code Editor")
                        }
                    },
                    label = { Text("Editor", fontSize = 10.sp) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Color.White,
                        selectedTextColor = Color.White,
                        unselectedIconColor = Color.Gray,
                        unselectedTextColor = Color.Gray,
                        indicatorColor = ActivePillColor
                    )
                )
                NavigationBarItem(
                    selected = currentTab == AppTab.PHP_SERVER,
                    onClick = { currentTab = AppTab.PHP_SERVER },
                    icon = { Icon(imageVector = Icons.Default.Dns, contentDescription = "PHP Server & MySQL Console") },
                    label = { Text("PHP Server", fontSize = 10.sp) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Color.White,
                        selectedTextColor = Color.White,
                        unselectedIconColor = Color.Gray,
                        unselectedTextColor = Color.Gray,
                        indicatorColor = ActivePillColor
                    )
                )
                NavigationBarItem(
                    selected = currentTab == AppTab.AI_ASSISTANT,
                    onClick = { currentTab = AppTab.AI_ASSISTANT },
                    icon = { Icon(imageVector = Icons.Default.AutoAwesome, contentDescription = "AI Assistant") },
                    label = { Text("AI Helper", fontSize = 10.sp) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Color.White,
                        selectedTextColor = Color.White,
                        unselectedIconColor = Color.Gray,
                        unselectedTextColor = Color.Gray,
                        indicatorColor = ActivePillColor
                    )
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(EditorBackground)
        ) {
            // Loading Spinner
            if (showLoadingIndicator) {
                Dialog(onDismissRequest = {}) {
                    Box(
                        modifier = Modifier
                            .size(100.dp)
                            .background(EditorCardBackground, shape = RoundedCornerShape(16.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = TerminalGreen)
                    }
                }
            }

            AnimatedContent(
                targetState = currentTab,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "NavigationTransition"
            ) { targetScreen ->
                when (targetScreen) {
                    AppTab.WORKSPACE -> {
                        WorkspaceScreen(
                            subFolder = currentSubFolder,
                            filesList = activeFilesList,
                            isExternal = externalTreeUri != null,
                            onFolderClick = { folderName ->
                                currentSubFolder = if (currentSubFolder.isEmpty()) folderName else "$currentSubFolder/$folderName"
                            },
                            onFileClick = { fileItem ->
                                activeFileRelativePath = fileItem.relativePath
                                activeFileExternalUri = fileItem.externalUri
                                coroutineScope.launch(Dispatchers.IO) {
                                    val text = WorkspaceManager.readFileContent(context, fileItem.relativePath, fileItem.externalUri)
                                    withContext(Dispatchers.Main) {
                                        activeFileContent = text
                                        originalFileContent = text
                                        currentTab = AppTab.CODE_EDITOR
                                    }
                                }
                            },
                            onBackClick = {
                                if (currentSubFolder.isNotEmpty()) {
                                    val parts = currentSubFolder.split("/")
                                    currentSubFolder = if (parts.size <= 1) "" else parts.dropLast(1).joinToString("/")
                                }
                            },
                            onLoadDemoClick = {
                                showLoadingIndicator = true
                                coroutineScope.launch {
                                    WorkspaceManager.loadDemoProject(context)
                                    externalTreeUri = null
                                    WorkspaceManager.currentExternalTreeUri = null
                                    currentSubFolder = ""
                                    refreshFiles()
                                    showLoadingIndicator = false
                                    Toast.makeText(context, "Loaded Pro-Database PHP Project (12 Database & Script files)!", Toast.LENGTH_LONG).show()
                                }
                            },
                            onCreateFileRequested = { showCreateFileDialog = true },
                            onDeleteRequested = { fileItem ->
                                coroutineScope.launch(Dispatchers.IO) {
                                    WorkspaceManager.deleteWorkspaceFile(context, fileItem.relativePath, fileItem.externalUri)
                                    withContext(Dispatchers.Main) {
                                        refreshFiles()
                                        Toast.makeText(context, "Successfully deleted: ${fileItem.name}", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                            onCloseExternalRequested = {
                                externalTreeUri = null
                                WorkspaceManager.currentExternalTreeUri = null
                                currentSubFolder = ""
                                refreshFiles()
                                Toast.makeText(context, "Returned to sandboxed offline workspace.", Toast.LENGTH_SHORT).show()
                            }
                        )
                    }

                    AppTab.SEARCH_REPLACE -> {
                        GlobalSearchReplaceScreen(
                            searchVal = searchQuery,
                            onSearchChange = { searchQuery = it },
                            replaceVal = replaceQuery,
                            onReplaceChange = { replaceQuery = it },
                            caseSensitive = isCaseSensitive,
                            onCaseToggle = { isCaseSensitive = !isCaseSensitive },
                            results = searchResults,
                            onSearchSubmit = {
                                showLoadingIndicator = true
                                coroutineScope.launch(Dispatchers.IO) {
                                    val resolved = WorkspaceManager.searchWorkspace(context, searchQuery, isCaseSensitive, externalTreeUri)
                                    withContext(Dispatchers.Main) {
                                        showLoadingIndicator = false
                                        searchResults = resolved
                                    }
                                }
                            },
                            onReplaceSubmit = {
                                showReplaceConfirmationDialog = true
                            },
                            onJumpToMatch = { resultElement, matchLine ->
                                activeFileRelativePath = resultElement.relativePath
                                activeFileExternalUri = resultElement.externalUri
                                coroutineScope.launch(Dispatchers.IO) {
                                    val text = WorkspaceManager.readFileContent(context, resultElement.relativePath, resultElement.externalUri)
                                    withContext(Dispatchers.Main) {
                                        activeFileContent = text
                                        originalFileContent = text
                                        currentTab = AppTab.CODE_EDITOR
                                        Toast.makeText(context, "Navigating to line ${matchLine.lineNumber}", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                        )
                    }

                    AppTab.CODE_EDITOR -> {
                        CodeEditorScreen(
                            activeFilePath = activeFileRelativePath,
                            fileContent = activeFileContent,
                            onContentChange = { activeFileContent = it },
                            onSave = {
                                activeFileRelativePath?.let { relPath ->
                                    coroutineScope.launch(Dispatchers.IO) {
                                        val isSaved = WorkspaceManager.saveFileContent(context, relPath, activeFileExternalUri, activeFileContent)
                                        withContext(Dispatchers.Main) {
                                            if (isSaved) {
                                                originalFileContent = activeFileContent
                                                Toast.makeText(context, "Modifications synchronized with disk successfully!", Toast.LENGTH_SHORT).show()
                                            } else {
                                                Toast.makeText(context, "Error updating storage", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                }
                            },
                            onDiscard = {
                                activeFileContent = originalFileContent
                                Toast.makeText(context, "Unsaved changes discarded.", Toast.LENGTH_SHORT).show()
                            },
                            onAskAiClick = {
                                activeFileRelativePath?.let { relPath ->
                                    aiQueryInput = "Review this code and verify SQL injections/vulnerabilities on file: '$relPath'"
                                    currentTab = AppTab.AI_ASSISTANT
                                }
                            },
                            onCloseEditor = {
                                if (activeFileContent != originalFileContent) {
                                    showEditorAlertDiscard = true
                                } else {
                                    activeFileRelativePath = null
                                    activeFileExternalUri = null
                                    currentTab = AppTab.WORKSPACE
                                }
                            }
                        )
                    }

                    AppTab.PHP_SERVER -> {
                        PhpServerScreen(
                            isServerRunning = isServerRunning,
                            onToggleServer = { isServerRunning = !isServerRunning },
                            filesList = activeFilesList,
                            selectedPhpFile = activeSelectedPhpToExecute,
                            onSelectPhpFile = { activeSelectedPhpToExecute = it },
                            onRunPhpFile = {
                                val targetFile = activeSelectedPhpToExecute
                                if (targetFile == null) {
                                    Toast.makeText(context, "Select a PHP script from the dropdown list first.", Toast.LENGTH_SHORT).show()
                                    return@PhpServerScreen
                                }
                                showLoadingIndicator = true
                                coroutineScope.launch(Dispatchers.IO) {
                                    val content = WorkspaceManager.readFileContent(context, targetFile.relativePath, targetFile.externalUri)
                                    val result = PHPSimulatorUtil.runPhpInterpreter(context, content)
                                    withContext(Dispatchers.Main) {
                                        showLoadingIndicator = false
                                        phpOutputTerminalState = result.consoleOutput
                                    }
                                }
                            },
                            phpOutputLog = phpOutputTerminalState,
                            sqlQueryText = mySqlExecutorQuery,
                            onSqlQueryChange = { mySqlExecutorQuery = it },
                            sqlCommandResult = mySqlConsoleResult,
                            onRunSQLQuery = {
                                val result = PHPSimulatorUtil.executeSQLConsole(context, mySqlExecutorQuery)
                                mySqlConsoleResult = result
                            },
                            onResetDatabase = {
                                PHPSimulatorUtil.resetDatabase(context)
                                mySqlConsoleResult = null
                                Toast.makeText(context, "Database Schema and records reset to pristine initial state!", Toast.LENGTH_SHORT).show()
                            }
                        )
                    }

                    AppTab.AI_ASSISTANT -> {
                        AiAssistantScreen(
                            activeFilePath = activeFileRelativePath,
                            activeFileContent = activeFileContent,
                            aiQuery = aiQueryInput,
                            onQueryChange = { aiQueryInput = it },
                            aiResult = aiResultText,
                            isLoading = aiIsLoading,
                            contextText = if (activeFileRelativePath != null) "Active file under review: $activeFileRelativePath (${activeFileContent.length} chars)" else "No active code file context loaded.",
                            onAskAi = {
                                aiIsLoading = true
                                aiResultText = "Synthesizing AI Code Intelligence analysis..."
                                coroutineScope.launch {
                                    val output = GeminiHelper.generateCodeRecommendation(activeFileContent, aiQueryInput)
                                    withContext(Dispatchers.Main) {
                                        aiIsLoading = false
                                        aiResultText = output
                                    }
                                }
                            }
                        )
                    }
                }
            }

            // Create File Dialog
            if (showCreateFileDialog) {
                AlertDialog(
                    onDismissRequest = { showCreateFileDialog = false },
                    containerColor = EditorCardBackground,
                    titleContentColor = Color.White,
                    textContentColor = Color.Gray,
                    title = { Text("Create Workspace File") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Provide complete name (e.g. index.php or login.php)")
                            OutlinedTextField(
                                value = newFileNameInput,
                                onValueChange = { newFileNameInput = it },
                                placeholder = { Text("config.php", color = Color.Gray) },
                                singleLine = true,
                                textStyle = TextStyle(color = Color.White),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = ElectricBlue,
                                    unfocusedBorderColor = EditorBorderColor
                                )
                            )
                        }
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                if (newFileNameInput.trim().isNotEmpty()) {
                                    val finalPath = newFileNameInput.trim()
                                    coroutineScope.launch(Dispatchers.IO) {
                                        val success = WorkspaceManager.createWorkspaceFile(
                                            context,
                                            finalPath,
                                            externalTreeUri,
                                            currentSubFolder,
                                            "<?php\n// New PHP File created via OSM Pro\n?>"
                                        )
                                        withContext(Dispatchers.Main) {
                                            if (success) {
                                                refreshFiles()
                                                newFileNameInput = ""
                                                showCreateFileDialog = false
                                                Toast.makeText(context, "Successfully created $finalPath", Toast.LENGTH_SHORT).show()
                                            } else {
                                                Toast.makeText(context, "Error writing file.", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                }
                            }
                        ) {
                            Text("Create", color = TerminalGreen)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showCreateFileDialog = false }) {
                            Text("Cancel", color = Color.White)
                        }
                    }
                )
            }

            // Discard Changes Warning Dialog
            if (showEditorAlertDiscard) {
                AlertDialog(
                    onDismissRequest = { showEditorAlertDiscard = false },
                    containerColor = EditorCardBackground,
                    titleContentColor = Color.White,
                    textContentColor = Color.Gray,
                    title = { Text("Discard Unsaved Work?") },
                    text = { Text("You have uncommitted modifications inside your code editor view. Discard changes anyways?") },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                showEditorAlertDiscard = false
                                activeFileRelativePath = null
                                activeFileExternalUri = null
                                activeFileContent = ""
                                originalFileContent = ""
                                currentTab = AppTab.WORKSPACE
                            }
                        ) {
                            Text("Discard", color = CrimsonAlert)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showEditorAlertDiscard = false }) {
                            Text("Cancel", color = Color.White)
                        }
                    }
                )
            }

            // Replace Confirmation Dialog
            if (showReplaceConfirmationDialog) {
                AlertDialog(
                    onDismissRequest = { showReplaceConfirmationDialog = false },
                    containerColor = EditorCardBackground,
                    titleContentColor = Color.White,
                    textContentColor = Color.Gray,
                    title = { Text("Launch Global Replace") },
                    text = {
                        Column {
                            Text("This operation executes across all directory files recursively. Highly secure, permanent rewrite.")
                            Spacer(modifier = Modifier.height(12.dp))
                            Text("Find: '$searchQuery'", fontWeight = FontWeight.Bold, color = CrimsonAlert)
                            Text("Replace with: '$replaceQuery'", fontWeight = FontWeight.Bold, color = TerminalGreen)
                        }
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                showReplaceConfirmationDialog = false
                                showLoadingIndicator = true
                                coroutineScope.launch(Dispatchers.IO) {
                                    val count = WorkspaceManager.replaceAllOccurrences(context, searchQuery, replaceQuery, externalTreeUri)
                                    val resolved = WorkspaceManager.searchWorkspace(context, searchQuery, isCaseSensitive, externalTreeUri)
                                    withContext(Dispatchers.Main) {
                                        showLoadingIndicator = false
                                        searchResults = resolved
                                        Toast.makeText(context, "Replaced $count occurrences across files!", Toast.LENGTH_LONG).show()
                                    }
                                }
                            }
                        ) {
                            Text("Replace All", color = TerminalGreen)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showReplaceConfirmationDialog = false }) {
                            Text("Cancel", color = Color.White)
                        }
                    }
                )
            }
        }
    }
}

// ---------------- SERVER & DATABASE SIMULATOR SCREEN ----------------
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhpServerScreen(
    isServerRunning: Boolean,
    onToggleServer: () -> Unit,
    filesList: List<FileItem>,
    selectedPhpFile: FileItem?,
    onSelectPhpFile: (FileItem) -> Unit,
    onRunPhpFile: () -> Unit,
    phpOutputLog: String,
    sqlQueryText: String,
    onSqlQueryChange: (String) -> Unit,
    sqlCommandResult: SQLQueryResult?,
    onRunSQLQuery: () -> Unit,
    onResetDatabase: () -> Unit
) {
    var isDropdownExpanded by remember { mutableStateOf(false) }
    val phpFiles = filesList.filter { it.name.endsWith(".php") && !it.isDirectory }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // TOP: GORGEOUS TOKYO NIGHT SERVER CONTROLLER
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = EditorCardBackground),
                border = BorderStroke(1.dp, if (isServerRunning) TerminalGreen else EditorBorderColor),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .background(
                                            color = if (isServerRunning) TerminalGreen else Color.Gray,
                                            shape = RoundedCornerShape(5.dp)
                                        )
                                )
                                Text(
                                    text = if (isServerRunning) "SERVER RUNNING" else "SERVER STATUS: OFFLINE",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isServerRunning) TerminalGreen else Color.White
                                )
                            }
                            Text(
                                text = if (isServerRunning) "Local Server active: http://localhost:8080" else "Start server to parse PHP script connections",
                                fontSize = 12.sp,
                                color = Color.LightGray
                            )
                        }

                        Button(
                            onClick = onToggleServer,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isServerRunning) CrimsonAlert else TerminalGreen
                            ),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                text = if (isServerRunning) "Stop Server" else "Start Server",
                                color = if (isServerRunning) Color.White else Color.Black,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        if (isServerRunning) {
            // PHP RUNNER MODULE
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = EditorCardBackground),
                    border = BorderStroke(1.dp, EditorBorderColor),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "⚡ Real PHP Script Execution Console",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )

                        Text(
                            text = "Select any script containing mysqli or PDO connects and run to inspect direct output loops:",
                            fontSize = 12.sp,
                            color = Color.Gray
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // PHP scripts Selector Dropdown
                            Box(modifier = Modifier.weight(1f)) {
                                OutlinedCard(
                                    colors = CardDefaults.cardColors(containerColor = EditorBackground),
                                    border = BorderStroke(1.dp, EditorBorderColor),
                                    onClick = { isDropdownExpanded = true }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = selectedPhpFile?.name ?: "Choose a PHP file...",
                                            color = Color.White,
                                            fontSize = 13.sp,
                                            fontFamily = FontFamily.Monospace,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Icon(imageVector = Icons.Default.ArrowDropDown, contentDescription = null, tint = Color.White)
                                    }
                                }

                                DropdownMenu(
                                    expanded = isDropdownExpanded,
                                    onDismissRequest = { isDropdownExpanded = false },
                                    modifier = Modifier.background(EditorCardBackground)
                                ) {
                                    if (phpFiles.isEmpty()) {
                                        DropdownMenuItem(
                                            text = { Text("No PHP Files in workspace", color = Color.Gray) },
                                            onClick = {}
                                        )
                                    } else {
                                        phpFiles.forEach { file ->
                                            DropdownMenuItem(
                                                text = { Text(file.name, color = Color.White, fontFamily = FontFamily.Monospace) },
                                                onClick = {
                                                    onSelectPhpFile(file)
                                                    isDropdownExpanded = false
                                                }
                                            )
                                        }
                                    }
                                }
                            }

                            Button(
                                onClick = onRunPhpFile,
                                colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Icon(imageVector = Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Text("Run code")
                                }
                            }
                        }

                        // Terminal Display Console
                        Text(
                            text = "Terminal Output Log:",
                            fontSize = 11.sp,
                            color = Color.Gray,
                            fontWeight = FontWeight.Bold
                        )

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 100.dp, max = 220.dp)
                                .background(VintageConsoleBg, RoundedCornerShape(8.dp))
                                .border(1.dp, EditorBorderColor, RoundedCornerShape(8.dp))
                                .verticalScroll(rememberScrollState())
                                .padding(12.dp)
                        ) {
                            Text(
                                text = phpOutputLog,
                                color = TerminalGreen,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                lineHeight = 16.sp
                            )
                        }
                    }
                }
            }

            // MYSQL WORKBENCH TERMINAL
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = EditorCardBackground),
                    border = BorderStroke(1.dp, EditorBorderColor),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "🛢 MySQL Workbench Console",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )

                            IconButton(
                                onClick = onResetDatabase,
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(imageVector = Icons.Default.Refresh, contentDescription = "Reset Database Tables", tint = CrimsonAlert)
                            }
                        }

                        Text(
                            text = "Query active SQLite-MySQL shim. Pre-loaded tables: 'users', 'posts', 'settings'. Execute ANSI MySQL query statements:",
                            fontSize = 12.sp,
                            color = Color.LightGray
                        )

                        // Quick buttons
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            item {
                                FilterChip(
                                    selected = false,
                                    onClick = { onSqlQueryChange("SELECT * FROM users;") },
                                    label = { Text("SELECT Users") },
                                    colors = FilterChipDefaults.filterChipColors(labelColor = Color.White)
                                )
                            }
                            item {
                                FilterChip(
                                    selected = false,
                                    onClick = { onSqlQueryChange("SELECT * FROM posts;") },
                                    label = { Text("SELECT Posts") },
                                    colors = FilterChipDefaults.filterChipColors(labelColor = Color.White)
                                )
                            }
                            item {
                                FilterChip(
                                    selected = false,
                                    onClick = { onSqlQueryChange("INSERT INTO users (username, email, status) VALUES ('KhatabCustomer', 'cust@local.io', 'ACTIVE');") },
                                    label = { Text("MOCK INSERT User") },
                                    colors = FilterChipDefaults.filterChipColors(labelColor = Color.White)
                                )
                            }
                            item {
                                FilterChip(
                                    selected = false,
                                    onClick = { onSqlQueryChange("CREATE TABLE orders (id INTEGER PRIMARY KEY, sku TEXT, total REAL);") },
                                    label = { Text("CREATE TABLE") },
                                    colors = FilterChipDefaults.filterChipColors(labelColor = Color.White)
                                )
                            }
                        }

                        OutlinedTextField(
                            value = sqlQueryText,
                            onValueChange = onSqlQueryChange,
                            textStyle = TextStyle(color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 13.sp),
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = ElectricBlue,
                                unfocusedBorderColor = EditorBorderColor
                            ),
                            maxLines = 4
                        )

                        Button(
                            onClick = onRunSQLQuery,
                            colors = ButtonDefaults.buttonColors(containerColor = TerminalGreen),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Execute Query (Real SQL Workbench)", color = Color.Black, fontWeight = FontWeight.Bold)
                        }

                        // SQL Query outcome panel
                        sqlCommandResult?.let { result ->
                            if (result.error != null) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(CrimsonAlert.copy(alpha = 0.2f), RoundedCornerShape(8.dp))
                                        .border(1.dp, CrimsonAlert, RoundedCornerShape(8.dp))
                                        .padding(12.dp)
                                ) {
                                    Text(text = "SQL error: ${result.error}", color = Color.Red, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                                }
                            } else {
                                Text(
                                    text = result.message ?: "Records generated successfully.",
                                    color = TerminalGreen,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )

                                // Render structured tables if columns are present
                                if (result.columns.isNotEmpty()) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState())
                                            .background(VintageConsoleBg, RoundedCornerShape(8.dp))
                                            .border(1.dp, EditorBorderColor, RoundedCornerShape(8.dp))
                                            .padding(8.dp)
                                    ) {
                                        // Header Row
                                        Row(modifier = Modifier.align(Alignment.Start)) {
                                            result.columns.forEach { colName ->
                                                Text(
                                                    text = colName.uppercase(),
                                                    fontWeight = FontWeight.Bold,
                                                    fontFamily = FontFamily.Monospace,
                                                    fontSize = 12.sp,
                                                    color = ElectricBlue,
                                                    modifier = Modifier
                                                        .width(130.dp)
                                                        .padding(6.dp)
                                                )
                                            }
                                        }
                                        Divider(color = EditorBorderColor)
                                        // Dynamic Rows
                                        result.rows.forEach { rowVals ->
                                            Row {
                                                rowVals.forEach { cell ->
                                                    Text(
                                                        text = cell,
                                                        fontFamily = FontFamily.Monospace,
                                                        fontSize = 12.sp,
                                                        color = Color.White,
                                                        modifier = Modifier
                                                            .width(130.dp)
                                                            .padding(6.dp),
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp)
                        .background(EditorCardBackground, RoundedCornerShape(16.dp))
                        .border(1.dp, EditorBorderColor, RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Icon(imageVector = Icons.Default.Dns, contentDescription = null, tint = Color.Gray, modifier = Modifier.size(56.dp))
                        Text(
                            text = "LAMP Sandbox Offline",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = "Toggle the 'Start Server' switch above to run secure mock server routers, test PHP connectors, execute SQL commands on our live workbench engine.",
                            fontSize = 12.sp,
                            color = Color.Gray,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

// ---------------- WORKSPACE VIEW SCREEN ----------------
@Composable
fun WorkspaceScreen(
    subFolder: String,
    filesList: List<FileItem>,
    isExternal: Boolean,
    onFolderClick: (String) -> Unit,
    onFileClick: (FileItem) -> Unit,
    onBackClick: () -> Unit,
    onCloseExternalRequested: () -> Unit,
    onLoadDemoClick: () -> Unit,
    onCreateFileRequested: () -> Unit,
    onDeleteRequested: (FileItem) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Active workspace identity
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(listOf(EditorCardBackground, EditorBackground)),
                    RoundedCornerShape(12.dp)
                )
                .border(1.dp, EditorBorderColor, RoundedCornerShape(12.dp))
                .padding(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isExternal) "🔌 Active Phone Folder" else "📦 In-Memory Offline Sandbox",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )

                    if (isExternal) {
                        TextButton(onClick = onCloseExternalRequested) {
                            Text("Exit External", color = CrimsonAlert)
                        }
                    }
                }
                Text(
                    text = if (isExternal) "You have loaded a direct device folder using the secure SAF provider interface. Modifications are synchronized immediately down to actual files!"
                    else "This represents a mock local sandbox storage workspace folder. Import ZIP projects or generate the preset DBMS files template via the demo load button below.",
                    fontSize = 12.sp,
                    color = Color.LightGray
                )
                if (filesList.isEmpty() && subFolder.isEmpty() && !isExternal) {
                    Button(
                        onClick = onLoadDemoClick,
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(imageVector = Icons.Default.Bolt, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text("Generate 12 php + mysql files template")
                        }
                    }
                }
            }
        }

        // Toolbar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(imageVector = Icons.Default.FolderOpen, contentDescription = null, tint = TerminalGreen, modifier = Modifier.size(16.dp))
                Text(
                    text = if (subFolder.isEmpty()) "/" else "/$subFolder",
                    fontSize = 13.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (subFolder.isNotEmpty()) {
                    IconButton(
                        onClick = onBackClick,
                        modifier = Modifier
                            .background(EditorCardBackground, RoundedCornerShape(8.dp))
                            .size(36.dp)
                    ) {
                        Icon(imageVector = Icons.Default.ArrowBack, contentDescription = "Parent Directory", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }

                IconButton(
                    onClick = onCreateFileRequested,
                    modifier = Modifier
                        .background(ElectricBlue, RoundedCornerShape(8.dp))
                        .size(36.dp)
                ) {
                    Icon(imageVector = Icons.Default.Add, contentDescription = "New File", tint = Color.White, modifier = Modifier.size(18.dp))
                }
            }
        }

        Divider(color = EditorBorderColor)

        // Contents display list
        if (filesList.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(imageVector = Icons.Default.FolderZip, contentDescription = null, tint = Color.DarkGray, modifier = Modifier.size(64.dp))
                    Text("No files currently inside of context", color = Color.Gray, fontSize = 13.sp)
                    Text("Select 'Open Folder' to load high performance actual codebases", color = Color.DarkGray, fontSize = 11.sp)
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filesList) { fileItem ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(EditorCardBackground, RoundedCornerShape(8.dp))
                            .border(1.dp, EditorBorderColor, RoundedCornerShape(8.dp))
                            .clickable {
                                if (fileItem.isDirectory) {
                                    onFolderClick(fileItem.name)
                                } else {
                                    onFileClick(fileItem)
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = if (fileItem.isDirectory) Icons.Default.Folder else Icons.Default.Description,
                                contentDescription = null,
                                tint = if (fileItem.isDirectory) ElectricBlue else Color.LightGray,
                                modifier = Modifier.size(24.dp)
                            )
                            Column {
                                Text(
                                    text = fileItem.name,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                                Text(
                                    text = if (fileItem.isDirectory) "Directory folder" else "${fileItem.size} Bytes | Relative path: ${fileItem.relativePath}",
                                    fontSize = 10.sp,
                                    color = Color.Gray,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        IconButton(
                            onClick = { onDeleteRequested(fileItem) },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(imageVector = Icons.Default.Delete, contentDescription = "Delete item", tint = Color.LightGray, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }
}

// ---------------- GLOBAL FIND & REPLACE SCREEN ----------------
@Composable
fun GlobalSearchReplaceScreen(
    searchVal: String,
    onSearchChange: (String) -> Unit,
    replaceVal: String,
    onReplaceChange: (String) -> Unit,
    caseSensitive: Boolean,
    onCaseToggle: () -> Unit,
    results: List<SearchResult>,
    onSearchSubmit: () -> Unit,
    onReplaceSubmit: () -> Unit,
    onJumpToMatch: (SearchResult, MatchLine) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(EditorCardBackground, RoundedCornerShape(12.dp))
                .border(1.dp, EditorBorderColor, RoundedCornerShape(12.dp))
                .padding(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = searchVal,
                    onValueChange = onSearchChange,
                    label = { Text("Find Text Keyword globally...") },
                    textStyle = TextStyle(color = Color.White, fontFamily = FontFamily.Monospace),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ElectricBlue,
                        unfocusedBorderColor = EditorBorderColor
                    )
                )

                OutlinedTextField(
                    value = replaceVal,
                    onValueChange = onReplaceChange,
                    label = { Text("Replace Globally With...") },
                    textStyle = TextStyle(color = Color.White, fontFamily = FontFamily.Monospace),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = TerminalGreen,
                        unfocusedBorderColor = EditorBorderColor
                    )
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = caseSensitive,
                            onCheckedChange = { onCaseToggle() },
                            colors = CheckboxDefaults.colors(checkedColor = ElectricBlue)
                        )
                        Text("Case Match", color = Color.White, fontSize = 13.sp)
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onSearchSubmit,
                            colors = ButtonDefaults.buttonColors(containerColor = EditorBackground),
                            border = BorderStroke(1.dp, EditorBorderColor)
                        ) {
                            Text("Scan All", color = Color.White)
                        }

                        if (searchVal.isNotEmpty()) {
                            Button(
                                onClick = onReplaceSubmit,
                                colors = ButtonDefaults.buttonColors(containerColor = TerminalGreen)
                            ) {
                                Text("Replace All", color = Color.Black, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        val totalMatches = results.sumOf { it.matches.size }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(EditorCardBackground, RoundedCornerShape(8.dp))
                .padding(12.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Search occurrences outcome logs:", fontSize = 11.sp, color = Color.Gray)
                Text("Matched $totalMatches in ${results.size} files", fontSize = 11.sp, color = TerminalGreen, fontWeight = FontWeight.Bold)
            }
        }

        if (results.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(imageVector = Icons.Default.SearchOff, contentDescription = null, tint = Color.DarkGray, modifier = Modifier.size(56.dp))
                    Text("No search elements found. Type keyword above.", color = Color.Gray, fontSize = 13.sp)
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(results) { res ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(EditorCardBackground, RoundedCornerShape(10.dp))
                            .border(1.dp, EditorBorderColor, RoundedCornerShape(10.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(imageVector = Icons.Default.Description, contentDescription = null, tint = ElectricBlue, modifier = Modifier.size(16.dp))
                            Text(text = res.relativePath, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                        }

                        Divider(color = EditorBorderColor)

                        res.matches.forEach { match ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onJumpToMatch(res, match) }
                                    .padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top
                            ) {
                                Text(
                                    text = "Line ${match.lineNumber}:",
                                    color = TerminalGreen,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier.width(60.dp)
                                )
                                Text(
                                    text = match.lineText.trim(),
                                    color = Color.LightGray,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(imageVector = Icons.Default.ArrowForward, contentDescription = null, tint = Color.Gray, modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------------- CODE EDITOR SCREEN ----------------
@Composable
fun CodeEditorScreen(
    activeFilePath: String?,
    fileContent: String,
    onContentChange: (String) -> Unit,
    onSave: () -> Unit,
    onDiscard: () -> Unit,
    onAskAiClick: () -> Unit,
    onCloseEditor: () -> Unit
) {
    if (activeFilePath == null) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(imageVector = Icons.Default.CodeOff, contentDescription = null, tint = Color.DarkGray, modifier = Modifier.size(64.dp))
                Text("Select a file from the Explorer tab to show the editor.", color = Color.Gray, fontSize = 13.sp)
            }
        }
    } else {
        Column(modifier = Modifier.fillMaxSize()) {
            // Editor Headers toolbar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(EditorCardBackground)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconButton(onClick = onCloseEditor) {
                        Icon(imageVector = Icons.Default.Close, contentDescription = "Close editor", tint = Color.White)
                    }
                    Column {
                        Text(
                            text = activeFilePath.substringAfterLast("/"),
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = activeFilePath,
                            color = Color.Gray,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    IconButton(onClick = onAskAiClick) {
                        Icon(imageVector = Icons.Default.AutoAwesome, contentDescription = "AI Audit", tint = TerminalGreen)
                    }
                    IconButton(onClick = onDiscard) {
                        Icon(imageVector = Icons.Default.Undo, contentDescription = "Discard changes", tint = CrimsonAlert)
                    }
                    Button(
                        onClick = onSave,
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)
                    ) {
                        Text("Save File", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Syntax helper shortcuts keyboard accessory
            val helperTags = listOf("<?php", "?>", "\$conn", "mysqli_query", "SELECT", "INSERT", "CREATE TABLE", "LIMIT", "WHERE", "users")
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(EditorBackground)
                    .border(1.dp, EditorBorderColor)
                    .padding(vertical = 4.dp, horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(helperTags) { tag ->
                    Box(
                        modifier = Modifier
                            .background(EditorCardBackground, RoundedCornerShape(4.dp))
                            .border(1.dp, EditorBorderColor, RoundedCornerShape(4.dp))
                            .clickable {
                                // Insert tag at cursor or general append simplified
                                onContentChange("$fileContent $tag")
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(text = tag, color = TerminalGreen, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                    }
                }
            }

            // Complete Editable Console Panel
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(VintageConsoleBg)
                    .padding(8.dp)
            ) {
                OutlinedTextField(
                    value = fileContent,
                    onValueChange = onContentChange,
                    textStyle = TextStyle(color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 13.sp),
                    modifier = Modifier.fillMaxSize(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color.Transparent,
                        unfocusedBorderColor = Color.Transparent
                    )
                )
            }
        }
    }
}

// ---------------- AI ASSISTANT CODE SCREEN ----------------
@Composable
fun AiAssistantScreen(
    activeFilePath: String?,
    activeFileContent: String,
    aiQuery: String,
    onQueryChange: (String) -> Unit,
    aiResult: String,
    isLoading: Boolean,
    contextText: String,
    onAskAi: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(EditorCardBackground, RoundedCornerShape(12.dp))
                .border(1.dp, EditorBorderColor, RoundedCornerShape(12.dp))
                .padding(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(imageVector = Icons.Default.AutoAwesome, contentDescription = null, tint = TerminalGreen)
                    Text("Gemini Code Assistant Pro", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
                Text(
                    text = contextText,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = Color.LightGray
                )
            }
        }

        OutlinedTextField(
            value = aiQuery,
            onValueChange = onQueryChange,
            label = { Text("Ask Gemini Security Audit, SQL fix or bug query...") },
            textStyle = TextStyle(color = Color.White),
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = ElectricBlue,
                unfocusedBorderColor = EditorBorderColor
            )
        )

        Button(
            onClick = onAskAi,
            enabled = !isLoading,
            colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp)
        ) {
            Text(if (isLoading) "Analyzing code structural blocks..." else "Audit with Gemini Pro AI", fontWeight = FontWeight.Bold)
        }

        Divider(color = EditorBorderColor)

        // Output Result Box
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(VintageConsoleBg, RoundedCornerShape(10.dp))
                .border(1.dp, EditorBorderColor, RoundedCornerShape(10.dp))
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            if (aiResult.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(imageVector = Icons.Default.Bolt, contentDescription = null, tint = Color.DarkGray, modifier = Modifier.size(48.dp))
                    Text("AI Output Suggestions will render here.", color = Color.Gray, fontSize = 12.sp)
                }
            } else {
                Text(
                    text = aiResult,
                    color = Color.White,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    lineHeight = 18.sp
                )
            }
        }
    }
}

// ---------------- CONSTANTS / UTILS FOR PERSISTABLE DOCUMENT BROWSER ----------------
object IntentConstantsUtils {
    fun getTakePersistableUriPermissionFlags(): Int {
        return android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
               android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    }
}
