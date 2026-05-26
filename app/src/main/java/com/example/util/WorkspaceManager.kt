package com.example.util

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class SearchResult(
    val relativePath: String,
    val matches: List<MatchLine>,
    val externalUri: String? = null // If not null, represents SAF file URI
)

data class MatchLine(
    val lineNumber: Int,
    val lineText: String,
    val startIndex: Int,
    val endIndex: Int
)

data class FileItem(
    val name: String,
    val relativePath: String,
    val isDirectory: Boolean,
    val size: Long,
    val isExpanded: Boolean = false,
    val depth: Int = 0,
    val externalUri: String? = null // Non-null if it is a SAF external file
)

object WorkspaceManager {
    private const val WORKSPACE_DIR_NAME = "osm_workspace"

    var currentExternalTreeUri: Uri? = null

    fun getWorkspaceDir(context: Context): File {
        val dir = File(context.filesDir, WORKSPACE_DIR_NAME)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    /**
     * Checks if the workspace has files in it.
     */
    fun hasFiles(context: Context): Boolean {
        val workspaceDir = getWorkspaceDir(context)
        val files = workspaceDir.listFiles()
        return !files.isNullOrEmpty()
    }

    /**
     * Deletes the entire workspace to reset or make space.
     */
    fun clearWorkspace(context: Context) {
        val workspaceDir = getWorkspaceDir(context)
        workspaceDir.deleteRecursively()
        workspaceDir.mkdirs()
    }

    /**
     * Unpacks a ZIP file from Uri into the workspace.
     */
    fun unpackZip(context: Context, zipUri: Uri): Boolean {
        val workspaceDir = getWorkspaceDir(context)
        workspaceDir.deleteRecursively()
        workspaceDir.mkdirs()

        try {
            context.contentResolver.openInputStream(zipUri)?.use { inputStream ->
                ZipInputStream(inputStream).use { zipInputStream ->
                    var entry = zipInputStream.nextEntry
                    while (entry != null) {
                        // Prevent potential Directory Traversal Vulnerability (Zip Slip)
                        val file = File(workspaceDir, entry.name)
                        if (!file.canonicalPath.startsWith(workspaceDir.canonicalPath)) {
                            entry = zipInputStream.nextEntry
                            continue
                        }

                        if (entry.isDirectory) {
                            file.mkdirs()
                        } else {
                            file.parentFile?.mkdirs()
                            file.outputStream().use { outputStream ->
                                zipInputStream.copyTo(outputStream)
                            }
                        }
                        zipInputStream.closeEntry()
                        entry = zipInputStream.nextEntry
                    }
                }
            }
            return true
        } catch (e: Exception) {
            e.printStackTrace()
            return false
        }
    }

    /**
     * Compresses the current workspace back into a ZIP and saves to Downloads using MediaStore.
     */
    fun packWorkspaceToZip(context: Context): Uri? {
        val workspaceDir = getWorkspaceDir(context)
        if (!workspaceDir.exists() || workspaceDir.listFiles().isNullOrEmpty()) {
            return null
        }

        try {
            // Step 1: Compress to a temporary cache file first
            val tempZipFile = File(context.cacheDir, "osm_project_updated.zip")
            if (tempZipFile.exists()) {
                tempZipFile.delete()
            }

            ZipOutputStream(tempZipFile.outputStream()).use { zipOut ->
                fun zipFile(fileToZip: File, fileName: String) {
                    if (fileToZip.isDirectory) {
                        val files = fileToZip.listFiles() ?: return
                        for (childFile in files) {
                            val subName = if (fileName.isEmpty()) childFile.name else "$fileName/${childFile.name}"
                            zipFile(childFile, subName)
                        }
                    } else {
                        val entry = ZipEntry(fileName)
                        zipOut.putNextEntry(entry)
                        fileToZip.inputStream().use { input ->
                            input.copyTo(zipOut)
                        }
                        zipOut.closeEntry()
                    }
                }
                zipFile(workspaceDir, "")
            }

            // Step 2: Use MediaStore to publish ZIP to public Downloads directory
            val resolver = context.contentResolver
            val contentValues = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "osm_project_updated_${System.currentTimeMillis() / 1000}.zip")
                put(MediaStore.MediaColumns.MIME_TYPE, "application/zip")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            }

            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, contentValues)
            if (uri != null) {
                resolver.openOutputStream(uri)?.use { outputStream ->
                    tempZipFile.inputStream().use { inputStream ->
                        inputStream.copyTo(outputStream)
                    }
                }
                return uri
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return null
    }

    /**
     * Loads a premium Demo PHP Project so the user has immediate code files to play with and edit.
     */
    fun loadDemoProject(context: Context) {
        val workspaceDir = getWorkspaceDir(context)
        workspaceDir.deleteRecursively()
        workspaceDir.mkdirs()

        val configDir = File(workspaceDir, "config")
        val includesDir = File(workspaceDir, "includes")
        val authDir = File(workspaceDir, "auth")
        val adminDir = File(workspaceDir, "admin")
        val apiDir = File(workspaceDir, "api")
        val assetsCssDir = File(workspaceDir, "assets/css")
        val assetsJsDir = File(workspaceDir, "assets/js")

        configDir.mkdirs()
        includesDir.mkdirs()
        authDir.mkdirs()
        adminDir.mkdirs()
        apiDir.mkdirs()
        assetsCssDir.mkdirs()
        assetsJsDir.mkdirs()

        // Write files
        File(configDir, "database.php").writeText("""<?php
// ==========================================
// OSM Manager Pro - Demo PHP Database Config
// ==========================================

define('DB_HOST', '127.0.0.1');
define('DB_USER', 'prime_khatab_admin');
define('DB_PASSWORD', 'KhatabSecurePassword2026!');
define('DB_NAME', 'osm_database_v1'); // Search for this & replace globally!
define('DB_PORT', '3306');

try {
    ${'$'}conn = new mysqli(DB_HOST, DB_USER, DB_PASSWORD, DB_NAME);
    if (${'$'}conn->connect_error) {
        throw new Exception("Connection Failed: " . ${'$'}conn->connect_error);
    }
} catch (Exception ${'$'}ex) {
    error_log(${'$'}ex->getMessage());
    die("Error connecting to database. Please check configurations.");
}
?>""", Charsets.UTF_8)

        File(configDir, "app.php").writeText("""<?php
// App core configurations
define('APP_NAME', 'OSM Prime Core');
define('APP_VERSION', '1.0.0');
define('BASE_URL', 'https://osm.prime.local/');
define('DB_SELECT_KEY', 'osm_database_v1'); // Database name referenced here
?>""", Charsets.UTF_8)

        File(workspaceDir, "index.php").writeText("""<?php
// Welcome page for the PHP Project
require_once 'config/app.php';
require_once 'config/database.php';

include 'includes/header.php';
?>
<div class="container py-5">
    <div class="p-5 mb-4 bg-light rounded-3 text-center">
        <h1 class="display-5 fw-bold">Welcome to <?= APP_NAME ?></h1>
        <p class="col-md-8 mx-auto fs-4">Database Connection Successful! Connected to "osm_database_v1" powered by Prime Khatab.</p>
        <hr class="my-4">
        <p>This is a legendary mock PHP codebase designed to test global search and replace properties inside the applet.</p>
    </div>
</div>
<?php
include 'includes/footer.php';
?>""", Charsets.UTF_8)

        File(includesDir, "header.php").writeText("""<!DOCTYPE html>
<html lang="en">
<head>
    <meta charset="UTF-8">
    <title><?= APP_NAME ?></title>
    <link rel="stylesheet" href="assets/css/style.css">
</head>
<body>""", Charsets.UTF_8)

        File(includesDir, "footer.php").writeText("""<footer class="footer bg-dark text-white py-4 mt-5">
    <div class="container text-center">
        <p class="mb-0">Created by Prime Khatab &copy; 2026. All rights Reserved.</p>
    </div>
</footer>
<script src="assets/js/main.js"></script>
</body>
</html>""", Charsets.UTF_8)

        File(includesDir, "db.php").writeText("""<?php
// Secondary helper to fetch connections
function get_pdo_connection() {
    ${'$'}host = '127.0.0.1';
    ${'$'}db   = 'osm_database_v1'; // Another place of database name
    ${'$'}user = 'prime_khatab_admin';
    ${'$'}pass = 'KhatabSecurePassword2026!';
    ${'$'}charset = 'utf8mb4';

    ${'$'}dsn = "mysql:host=${'$'}host;dbname=${'$'}db;charset=${'$'}charset";
    try {
         return new PDO(${'$'}dsn, ${'$'}user, ${'$'}pass, [
             PDO::ATTR_ERRMODE            => PDO::ERRMODE_EXCEPTION,
             PDO::ATTR_DEFAULT_FETCH_MODE => PDO::FETCH_ASSOC,
          ]);
    } catch (\PDOException ${'$'}e) {
          throw new \PDOException(${'$'}e->getMessage(), (int)${'$'}e->getCode());
    }
}
?>""", Charsets.UTF_8)

        File(authDir, "login.php").writeText("""<?php
require_once '../config/database.php';
require_once '../includes/db.php';

session_start();

if (${'$'}_SERVER['REQUEST_METHOD'] === 'POST') {
    ${'$'}user = ${'$'}_POST['username'];
    ${'$'}pass = ${'$'}_POST['password'];

    // Select database check
    ${'$'}db_name = 'osm_database_v1';
    ${'$'}pdo = get_pdo_connection();
    ${'$'}stmt = ${'$'}pdo->prepare("SELECT * FROM users WHERE username = ?");
    ${'$'}stmt->execute([${'$'}user]);
    ${'$'}member = ${'$'}stmt->fetch();

    if (${'$'}member && password_verify(${'$'}pass, ${'$'}member['password'])) {
        ${'$'}_SESSION['user_id'] = ${'$'}member['id'];
        header("Location: ../admin/users.php");
        exit;
    }
}
?>""", Charsets.UTF_8)

        File(authDir, "register.php").writeText("""<?php
require_once '../config/database.php';
// Registration logic for database: osm_database_v1
?>""", Charsets.UTF_8)

        File(adminDir, "users.php").writeText("""<?php
require_once '../config/database.php';
require_once '../includes/db.php';

// Displaying users loaded from table inside osm_database_v1
${'$'}dbConn = get_pdo_connection();
${'$'}users = ${'$'}dbConn->query("SELECT id, username, email FROM users")->fetchAll();
?>
<h2>Admin Panel - Users</h2>
<ul>
    <?php foreach (${'$'}users as ${'$'}u): ?>
        <li><?= htmlspecialchars(${'$'}u['username']) ?> (<?= htmlspecialchars(${'$'}u['email']) ?>)</li>
    <?php endforeach; ?>
</ul>""", Charsets.UTF_8)

        File(apiDir, "get_users.php").writeText("""<?php
header('Content-Type: application/json');
require_once '../includes/db.php';

try {
    // API response query for database osm_database_v1
    ${'$'}pdo = get_pdo_connection();
    ${'$'}stmt = ${'$'}pdo->query("SELECT username, email FROM users ORDER BY username ASC");
    echo json_encode(${'$'}stmt->fetchAll());
} catch (Exception ${'$'}e) {
    echo json_encode(['error' => ${'$'}e->getMessage()]);
}
?>""", Charsets.UTF_8)

        File(assetsCssDir, "style.css").writeText("""/* Main styles for OSM Prime */
body {
    background-color: #0e0f14;
    color: #e0e0e0;
    font-family: 'Segoe UI', Tahoma, Geneva, Verdana, sans-serif;
}
.container {
    max-width: 960px;
    margin: 40px auto;
}
.p-5 {
    padding: 3rem !important;
}
.bg-light {
    background-color: #1e2030 !important;
    border: 1px solid #2e3047;
}""", Charsets.UTF_8)

        File(assetsJsDir, "main.js").writeText("""// Principal JS routines
document.addEventListener('DOMContentLoaded', () => {
    console.log("OSM Project initialized. Developed by Prime Khatab.");
});""", Charsets.UTF_8)
    }

    /**
     * Lists files from either local sandbox folder OR SAF opened directory Uri
     */
    fun listWorkspaceDir(context: Context, subFolder: String, externalTreeUri: Uri?): List<FileItem> {
        if (externalTreeUri != null) {
            // Traverse SAF Document tree
            return listExternalSAFDirectory(context, externalTreeUri, subFolder)
        }

        // Browse the conventional Sandbox File System
        val workspaceDir = getWorkspaceDir(context)
        val targetDir = if (subFolder.isEmpty()) workspaceDir else File(workspaceDir, subFolder)
        val list = targetDir.listFiles() ?: return emptyList()

        return list.sortedWith(compareBy({ !it.isDirectory }, { it.name })).map { f ->
            val relative = f.relativeTo(workspaceDir).path
            FileItem(
                name = f.name,
                relativePath = relative,
                isDirectory = f.isDirectory,
                size = f.length()
            )
        }
    }

    /**
     * Lists files from a selected Storage Access Framework Directory
     */
    private fun listExternalSAFDirectory(context: Context, treeUri: Uri, subFolder: String): List<FileItem> {
        val rootNode = DocumentFile.fromTreeUri(context, treeUri) ?: return emptyList()
        val targetNode = if (subFolder.isEmpty()) rootNode else findSAFSubfolder(rootNode, subFolder) ?: return emptyList()
        
        val children = targetNode.listFiles()
        return children.sortedWith(compareBy({ !it.isDirectory }, { it.name ?: "" })).map { doc ->
            val path = if (subFolder.isEmpty()) doc.name ?: "" else "$subFolder/${doc.name ?: ""}"
            FileItem(
                name = doc.name ?: "Unnamed",
                relativePath = path,
                isDirectory = doc.isDirectory,
                size = doc.length(),
                externalUri = doc.uri.toString()
            )
        }
    }

    private fun findSAFSubfolder(root: DocumentFile, subFolder: String): DocumentFile? {
        val paths = subFolder.split("/")
        var current: DocumentFile? = root
        for (part in paths) {
            if (part.isEmpty()) continue
            current = current?.findFile(part)
            if (current == null || !current.isDirectory) return null
        }
        return current
    }

    /**
     * Searches all text-based files recursively in current workspace (Local or SAF Directory).
     */
    fun searchWorkspace(
        context: Context,
        query: String,
        caseSensitive: Boolean = false,
        externalTreeUri: Uri? = null
    ): List<SearchResult> {
        if (query.isEmpty()) return emptyList()
        val results = mutableListOf<SearchResult>()
        val binaryExtensions = setOf("png", "jpg", "jpeg", "gif", "webp", "zip", "pdf", "ico", "exe", "apk", "jar")

        if (externalTreeUri != null) {
            val root = DocumentFile.fromTreeUri(context, externalTreeUri) ?: return emptyList()
            fun searchSAFNode(node: DocumentFile, relativePath: String) {
                if (node.isDirectory) {
                    val list = node.listFiles()
                    for (child in list) {
                        val childPath = if (relativePath.isEmpty()) child.name ?: "" else "$relativePath/${child.name ?: ""}"
                        searchSAFNode(child, childPath)
                    }
                } else if (node.isFile) {
                    val name = node.name?.lowercase() ?: ""
                    val ext = name.substringAfterLast('.', "")
                    if (!binaryExtensions.contains(ext)) {
                        try {
                            context.contentResolver.openInputStream(node.uri)?.use { stream ->
                                val text = stream.bufferedReader(Charsets.UTF_8).readText()
                                val matches = findMatchesInContent(text, query, caseSensitive)
                                if (matches.isNotEmpty()) {
                                    results.add(SearchResult(relativePath, matches, node.uri.toString()))
                                }
                            }
                        } catch (e: Exception) {}
                    }
                }
            }
            searchSAFNode(root, "")
            return results
        }

        // Local Sandbox Search
        val workspaceDir = getWorkspaceDir(context)
        if (!workspaceDir.exists()) return emptyList()

        workspaceDir.walkTopDown().forEach { file ->
            if (file.isFile && !binaryExtensions.contains(file.extension.lowercase())) {
                try {
                    val fileText = file.readText(Charsets.UTF_8)
                    val matches = findMatchesInContent(fileText, query, caseSensitive)
                    if (matches.isNotEmpty()) {
                        val relativePath = file.relativeTo(workspaceDir).path
                        results.add(SearchResult(relativePath, matches))
                    }
                } catch (e: Exception) {}
            }
        }
        return results
    }

    private fun findMatchesInContent(text: String, query: String, caseSensitive: Boolean): List<MatchLine> {
        val lines = text.split("\n")
        val fileMatches = mutableListOf<MatchLine>()
        lines.forEachIndexed { index, lineText ->
            var tempLine = lineText
            var tempQuery = query
            if (!caseSensitive) {
                tempLine = tempLine.lowercase()
                tempQuery = tempQuery.lowercase()
            }

            var startIndex = tempLine.indexOf(tempQuery)
            while (startIndex != -1) {
                val endIndex = startIndex + query.length
                fileMatches.add(
                    MatchLine(
                        lineNumber = index + 1,
                        lineText = lineText,
                        startIndex = startIndex,
                        endIndex = endIndex
                    )
                )
                startIndex = tempLine.indexOf(tempQuery, startIndex + 1)
            }
        }
        return fileMatches
    }

    /**
     * Replaces ALL occurrences of findStr with replaceStr across ALL workspace items (real-time & unlimited)
     */
    fun replaceAllOccurrences(
        context: Context,
        findStr: String,
        replaceStr: String,
        externalTreeUri: Uri? = null
    ): Int {
        if (findStr.isEmpty()) return 0
        var totalReplaced = 0
        val binaryExtensions = setOf("png", "jpg", "jpeg", "gif", "webp", "zip", "pdf", "ico", "exe", "apk", "jar")

        if (externalTreeUri != null) {
            val root = DocumentFile.fromTreeUri(context, externalTreeUri) ?: return 0
            fun replaceSAFNode(node: DocumentFile) {
                if (node.isDirectory) {
                    val list = node.listFiles()
                    for (child in list) {
                        replaceSAFNode(child)
                    }
                } else if (node.isFile) {
                    val name = node.name?.lowercase() ?: ""
                    val ext = name.substringAfterLast('.', "")
                    if (!binaryExtensions.contains(ext)) {
                        try {
                            var originalText = ""
                            context.contentResolver.openInputStream(node.uri)?.use { stream ->
                                originalText = stream.bufferedReader(Charsets.UTF_8).readText()
                            }

                            if (originalText.contains(findStr)) {
                                val updatedText = originalText.replace(findStr, replaceStr)
                                context.contentResolver.openOutputStream(node.uri, "rwt")?.use { out ->
                                    out.write(updatedText.toByteArray(Charsets.UTF_8))
                                }

                                // Count matches
                                var count = 0
                                var index = originalText.indexOf(findStr)
                                while (index != -1) {
                                    count++
                                    index = originalText.indexOf(findStr, index + findStr.length)
                                }
                                totalReplaced += count
                            }
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                    }
                }
            }
            replaceSAFNode(root)
            return totalReplaced
        }

        // Local Workspace Sandbox Replace
        val workspaceDir = getWorkspaceDir(context)
        if (!workspaceDir.exists()) return 0

        workspaceDir.walkTopDown().forEach { file ->
            if (file.isFile && !binaryExtensions.contains(file.extension.lowercase())) {
                try {
                    val originalText = file.readText(Charsets.UTF_8)
                    if (originalText.contains(findStr)) {
                        val updatedText = originalText.replace(findStr, replaceStr)
                        file.writeText(updatedText, Charsets.UTF_8)

                        var count = 0
                        var index = originalText.indexOf(findStr)
                        while (index != -1) {
                            count++
                            index = originalText.indexOf(findStr, index + findStr.length)
                        }
                        totalReplaced += count
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }
        return totalReplaced
    }

    /**
     * Reads file content by deciding between Local Sandbox or SAF external Uri path
     */
    fun readFileContent(context: Context, relativePath: String, externalUri: String?): String {
        if (externalUri != null) {
            return try {
                context.contentResolver.openInputStream(Uri.parse(externalUri))?.use { input ->
                    input.bufferedReader(Charsets.UTF_8).readText()
                } ?: "Error reading external file."
            } catch (e: Exception) {
                "Error opening external file: ${e.message}"
            }
        }

        // Sandbox read
        val workspaceDir = getWorkspaceDir(context)
        val file = File(workspaceDir, relativePath)
        return if (file.exists() && file.isFile) {
            try {
                file.readText(Charsets.UTF_8)
            } catch (e: Exception) {
                "Error reading file."
            }
        } else {
            "Error: File does not exist."
        }
    }

    /**
     * Writes file content to either Local Sandbox OR SAF external target file
     */
    fun saveFileContent(context: Context, relativePath: String, externalUri: String?, content: String): Boolean {
        if (externalUri != null) {
            return try {
                context.contentResolver.openOutputStream(Uri.parse(externalUri), "rwt")?.use { out ->
                    out.write(content.toByteArray(Charsets.UTF_8))
                }
                true
            } catch (e: Exception) {
                e.printStackTrace()
                false
            }
        }

        val workspaceDir = getWorkspaceDir(context)
        val file = File(workspaceDir, relativePath)
        return try {
            file.writeText(content, Charsets.UTF_8)
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    /**
     * Creates document/file in Sandbox OR SAF workspace subfolder
     */
    fun createWorkspaceFile(
        context: Context,
        relativePath: String,
        externalTreeUri: Uri?,
        subFolder: String,
        initialContent: String = ""
    ): Boolean {
        if (externalTreeUri != null) {
            return try {
                val root = DocumentFile.fromTreeUri(context, externalTreeUri) ?: return false
                val targetDir = if (subFolder.isEmpty()) root else findSAFSubfolder(root, subFolder) ?: return false
                
                // Extract file name
                val fileName = relativePath.substringAfterLast("/")
                val mime = if (fileName.endsWith(".php")) "text/plain" else "text/plain"
                val file = targetDir.createFile(mime, fileName) ?: return false
                
                context.contentResolver.openOutputStream(file.uri)?.use { out ->
                    out.write(initialContent.toByteArray(Charsets.UTF_8))
                }
                true
            } catch (e: Exception) {
                e.printStackTrace()
                false
            }
        }

        // Sandbox create
        val workspaceDir = getWorkspaceDir(context)
        val file = File(workspaceDir, relativePath)
        return try {
            file.parentFile?.mkdirs()
            file.writeText(initialContent, Charsets.UTF_8)
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    /**
     * Deletes a file in either Sandbox or external SAF Directory
     */
    fun deleteWorkspaceFile(context: Context, relativePath: String, externalUri: String?): Boolean {
        if (externalUri != null) {
            return try {
                val file = DocumentFile.fromSingleUri(context, Uri.parse(externalUri))
                file?.delete() ?: false
            } catch (e: Exception) {
                e.printStackTrace()
                false
            }
        }

        val workspaceDir = getWorkspaceDir(context)
        val file = File(workspaceDir, relativePath)
        return try {
            file.deleteRecursively()
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }
}
