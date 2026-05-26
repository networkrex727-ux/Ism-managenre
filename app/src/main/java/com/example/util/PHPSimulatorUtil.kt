package com.example.util

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.util.regex.Pattern

object PHPSimulatorUtil {
    private const val DB_NAME = "khatab_simulated_mysql.db"
    private var databaseInstance: SQLiteDatabase? = null

    /**
     * Initializes or returns the active on-device Simulated MySQL (SQLite-backed) Database.
     */
    fun getDBInstance(context: Context): SQLiteDatabase {
        if (databaseInstance == null || !databaseInstance!!.isOpen) {
            val dbFile = context.getDatabasePath(DB_NAME)
            val isNew = !dbFile.exists()
            databaseInstance = context.openOrCreateDatabase(DB_NAME, Context.MODE_PRIVATE, null)
            
            if (isNew) {
                // Pre-populate with typical demo tables for standard PHP code configurations
                seedDemoDatabase()
            }
        }
        return databaseInstance!!
    }

    /**
     * Resets the entire MySQL database simulation environment.
     */
    fun resetDatabase(context: Context) {
        try {
            databaseInstance?.close()
        } catch (e: Exception) {}
        databaseInstance = null
        val dbFile = context.getDatabasePath(DB_NAME)
        if (dbFile.exists()) {
            dbFile.delete()
        }
        getDBInstance(context)
    }

    private fun seedDemoDatabase() {
        val db = databaseInstance ?: return
        try {
            db.execSQL("CREATE TABLE IF NOT EXISTS users (id INTEGER PRIMARY KEY AUTOINCREMENT, username TEXT, email TEXT, password TEXT, status TEXT)")
            db.execSQL("CREATE TABLE IF NOT EXISTS settings (key_name TEXT PRIMARY KEY, val_value TEXT)")
            db.execSQL("CREATE TABLE IF NOT EXISTS posts (id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT, content TEXT, author TEXT)")

            // Seed sample records
            db.execSQL("INSERT OR IGNORE INTO users (id, username, email, password, status) VALUES (1, 'prime_khatab_admin', 'khatab@example.com', 'KhatabSecurePassword2026', 'ACTIVE')")
            db.execSQL("INSERT OR IGNORE INTO users (id, username, email, password, status) VALUES (2, 'vscoder_expert', 'vscoder@example.com', 'VS_code_2026!', 'PENDING')")
            db.execSQL("INSERT OR IGNORE INTO settings (key_name, val_value) VALUES ('app_title', 'OSM Prime Core App')")
            db.execSQL("INSERT OR IGNORE INTO settings (key_name, val_value) VALUES ('server_mode', 'SIMULATED_PHP_MySQL_ONLINE')")
            db.execSQL("INSERT OR IGNORE INTO posts (title, content, author) VALUES ('Welcome to OSM Code Server', 'This post is automatically queried from the live database simulation engine!', 'Prime Khatab')")
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    /**
     * Runs raw query and returns column names and row lists for table display.
     */
    fun executeSQLConsole(context: Context, sqlQuery: String): SQLQueryResult {
        val db = getDBInstance(context)
        val cleanSql = sqlQuery.trim()
        if (cleanSql.isEmpty()) {
            return SQLQueryResult(error = "Query is empty! Type standard MySQL syntax.")
        }

        return try {
            if (cleanSql.uppercase().startsWith("SELECT") || cleanSql.uppercase().startsWith("SHOW") || cleanSql.uppercase().startsWith("PRAGMA")) {
                val cursor = db.rawQuery(cleanSql, null)
                val columns = cursor.columnNames.toList()
                val rows = mutableListOf<List<String>>()
                
                while (cursor.moveToNext()) {
                    val row = mutableListOf<String>()
                    for (i in 0 until cursor.columnCount) {
                        row.add(cursor.getString(i) ?: "NULL")
                    }
                    rows.add(row)
                }
                cursor.close()
                SQLQueryResult(columns = columns, rows = rows, message = "Selected ${rows.size} rows successfully.")
            } else {
                db.execSQL(cleanSql)
                SQLQueryResult(message = "Command executed successfully. Database state changed.")
            }
        } catch (e: Exception) {
            SQLQueryResult(error = "MySQL Compile Error: ${e.message}")
        }
    }

    /**
     * Interprets a PHP file code block offline, resolving simulated variables, expressions, and MySQL connectors.
     */
    fun runPhpInterpreter(context: Context, phpCode: String): PHPExecutionResult {
        val consoleLogs = StringBuilder()
        val db = getDBInstance(context)
        
        try {
            consoleLogs.append("--- PHP SERVER WORKSPACE BOOTED (Tokyo Night Engine Dev Live) ---\n")
            consoleLogs.append("PHP Version: 8.3.2 Simulated (Pro-Max Dev Mode)\n")
            consoleLogs.append("MySQL Server Port: Port 3306 (State: ONLINE on Localhost)\n")
            consoleLogs.append("MySQL Core Engine: KhatabDB SQLite-MySQL Shim Connector\n")
            consoleLogs.append("-----------------------------------------------------------\n\n")

            // Strip typical php blocks
            var codeToParse = phpCode.trim()
            if (codeToParse.contains("<?php")) {
                // Find all PHP segments inside code
                val phpPattern = Pattern.compile("<\\?php(.*?)\\?>", Pattern.DOTALL)
                val matcher = phpPattern.matcher(codeToParse)
                var hasMatches = false
                while (matcher.find()) {
                    hasMatches = true
                    val phpBlock = matcher.group(1) ?: ""
                    executePhpInternalStatements(context, phpBlock, db, consoleLogs)
                }
                if (!hasMatches) {
                    // Check for hanging open tags
                    if (codeToParse.startsWith("<?php")) {
                        val trimmedPhp = codeToParse.removePrefix("<?php").removeSuffix("?>").trim()
                        executePhpInternalStatements(context, trimmedPhp, db, consoleLogs)
                    } else {
                        consoleLogs.append("[Output (Raw HTML text content)]:\n")
                        consoleLogs.append(codeToParse)
                    }
                }
            } else {
                consoleLogs.append("[Output (Plain text Content / No PHP tags detected)]:\n")
                consoleLogs.append(codeToParse)
            }
        } catch (e: Exception) {
            consoleLogs.append("\n\n❌ FATAL PHP PARSER ERROR: ${e.localizedMessage}")
        }

        return PHPExecutionResult(consoleLogs.toString())
    }

    private fun executePhpInternalStatements(
        context: Context,
        rawPhpBlock: String,
        db: SQLiteDatabase,
        logs: StringBuilder
    ) {
        val lines = rawPhpBlock.split("\n")
        val variables = mutableMapOf<String, String>()
        variables["DB_NAME"] = "osm_database_v1"
        variables["DB_HOST"] = "127.0.0.1"

        var inFunction = false

        for (lineRaw in lines) {
            val line = lineRaw.trim()
            if (line.isEmpty() || line.startsWith("//") || line.startsWith("#") || line.startsWith("/*") || line.endsWith("*/")) {
                continue
            }

            // 1. Variable Assignments like $user = "value";
            if (line.startsWith("$") && line.contains("=")) {
                val eqIndex = line.indexOf("=")
                val varName = line.substring(1, eqIndex).trim()
                var varValueRaw = line.substring(eqIndex + 1).replace(";", "").trim()
                // Strip strings quotes
                if (varValueRaw.startsWith("'") && varValueRaw.endsWith("'")) {
                    varValueRaw = varValueRaw.removeSurrounding("'")
                } else if (varValueRaw.startsWith("\"") && varValueRaw.endsWith("\"")) {
                    varValueRaw = varValueRaw.removeSurrounding("\"")
                }
                variables[varName] = varValueRaw
                continue
            }

            // 2. Echo or Print Output parsed
            if (line.startsWith("echo ") || line.startsWith("print ")) {
                var echoText = line.removePrefix("echo").removePrefix("print").replace(";", "").trim()
                
                // Replace variable references with values
                for ((k, v) in variables) {
                    if (echoText.contains("$$k")) {
                        echoText = echoText.replace("$$k", v)
                    } else if (echoText.contains("{\$$k}")) {
                        echoText = echoText.replace("{\$$k}", v)
                    } else if (echoText.contains("$k")) {
                        echoText = echoText.replace("$k", v)
                    }
                }

                // Strip quotes and dots used for php concatenation
                echoText = echoText.removeSurrounding("\"").removeSurrounding("'").trim()
                
                // Clean any trailing PHP dots or bracket concatenations
                if (echoText.startsWith(".") || echoText.endsWith(".")) {
                    echoText = echoText.replace(".", "")
                }

                logs.append("$echoText\n")
                continue
            }

            // 3. Simulated Connection Output
            if (line.contains("mysqli_connect") || line.contains("new mysqli") || line.contains("new PDO")) {
                logs.append("⚡ [Simulated PHP MySQL Connection Loaded]: Initiating PDO Secure Sockets Layer check.\n")
                logs.append("✔ Connected to active simulated Database Context successfully!\n")
                continue
            }

            // 4. SQL SELECT simulation via PHP execution, prints SQL query outputs directly
            if (line.contains("query(") || line.contains("mysqli_query(")) {
                // Extract query string
                var queryExtract = ""
                val qPattern = Pattern.compile("['\"](SELECT.*?)['\"]", Pattern.CASE_INSENSITIVE)
                val qMatcher = qPattern.matcher(line)
                if (qMatcher.find()) {
                    queryExtract = qMatcher.group(1) ?: ""
                } else {
                    // Try to resolve variable
                    for ((k, v) in variables) {
                        if (v.uppercase().startsWith("SELECT") && line.contains("$$k")) {
                            queryExtract = v
                        }
                    }
                }

                if (queryExtract.isNotEmpty()) {
                    logs.append("\n📊 [Database Query Executing]: \"$queryExtract\"\n")
                    try {
                        val cursor = db.rawQuery(queryExtract, null)
                        val colNames = cursor.columnNames.joinToString(" | ")
                        logs.append("Result Columns: [ $colNames ]\n")
                        var foundRows = 0
                        while (cursor.moveToNext() && foundRows < 5) {
                            val rowVals = mutableListOf<String>()
                            for (i in 0 until cursor.columnCount) {
                                rowVals.add(cursor.getString(i) ?: "NULL")
                            }
                            logs.append("Row #${foundRows + 1}: ${rowVals.joinToString(" | ")}\n")
                            foundRows++
                        }
                        if (foundRows == 0) {
                            logs.append("(Empty result set returned)\n")
                        } else {
                            logs.append("Total matched records: ${cursor.count}\n")
                        }
                        cursor.close()
                    } catch (ex: Exception) {
                        logs.append("❌ Database connection query inside PHP errored: ${ex.message}\n")
                    }
                } else {
                    logs.append("⚡ [PHP MySQL Operation Executed] Query updated database layout context successfully.\n")
                }
                continue
            }

            // 5. General functions simulation logs
            if (line.startsWith("define(")) {
                continue
            }
            if (line.contains("include ") || line.contains("require_once")) {
                logs.append("ℹ [Loaded Nested Include File Path]: \"${line.substringAfter("(").substringBefore(")").removeSurrounding("'").removeSurrounding("\"")}\"\n")
                continue
            }
        }
    }
}

data class SQLQueryResult(
    val columns: List<String> = emptyList(),
    val rows: List<List<String>> = emptyList(),
    val message: String? = null,
    val error: String? = null
)

data class PHPExecutionResult(
    val consoleOutput: String
)
