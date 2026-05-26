package com.example.util

import android.util.Log
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object GeminiHelper {
    private const val TAG = "GeminiHelper"
    private val client = OkHttpClient.Builder()
        .connectTimeout(60, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    /**
     * Determines whether the Gemini API key is configured and non-empty.
     */
    fun isKeyConfigured(): Boolean {
        return try {
            val key = BuildConfig.GEMINI_API_KEY
            key.isNotEmpty() && key != "MY_GEMINI_API_KEY"
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Calls Gemini 3.5 Flash API directly using HTTP POST, avoiding library compilation bugs.
     */
    suspend fun generateCodeRecommendation(codeContext: String, userQuestion: String): String = withContext(Dispatchers.IO) {
        val apiKey = try {
            BuildConfig.GEMINI_API_KEY
        } catch (e: Exception) {
            ""
        }

        if (apiKey.isEmpty() || apiKey == "MY_GEMINI_API_KEY") {
            return@withContext "API Key not configured! Please set GEMINI_API_KEY inside the AI Studio Secrets panel."
        }

        val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash:generateContent?key=$apiKey"
        val mediaType = "application/json; charset=utf-8".toMediaType()

        // Construct standard prompt JSON
        val promptText = """
            System Role: You are the 'OSM Code Assistant', developed by Prime Khatab for mobile developers. 
            You must inspect code files and answer user queries beautifully, precisely, and with functional PHP/Code guidance.
            Keep responses very helpful, focusing on code fixes, global search/replace hints, or optimizing DB connections.
            
            Code File Context:
            ```
            $codeContext
            ```
            
            User's Request: 
            $userQuestion
        """.trimIndent()

        try {
            val requestBodyJson = JSONObject().apply {
                val contentsArray = JSONArray().apply {
                    put(JSONObject().apply {
                        val partsArray = JSONArray().apply {
                            put(JSONObject().apply {
                                put("text", promptText)
                            })
                        }
                        put("parts", partsArray)
                    })
                }
                put("contents", contentsArray)

                // Optional system instruction
                put("systemInstruction", JSONObject().apply {
                    put("parts", JSONArray().apply {
                        put(JSONObject().apply {
                            put("text", "You are the pro developer AI. Keep your answers concise, structured, with clear PHP code blocks.")
                        })
                    })
                })
                
                // Add generation config
                put("generationConfig", JSONObject().apply {
                    put("temperature", 0.3)
                    put("maxOutputTokens", 1548)
                })
            }

            val request = Request.Builder()
                .url(endpoint)
                .post(requestBodyJson.toString().toRequestBody(mediaType))
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val errBody = response.body?.string() ?: ""
                    Log.e(TAG, "API Error: Code: ${response.code}, Body: $errBody")
                    return@withContext "Error calling Gemini API: Server returned code ${response.code}. Details: $errBody\n\nEnsure your API Key is valid."
                }

                val responseBody = response.body?.string() ?: ""
                val responseJson = JSONObject(responseBody)
                val candidates = responseJson.optJSONArray("candidates")
                if (candidates != null && candidates.length() > 0) {
                    val firstCandidate = candidates.getJSONObject(0)
                    val content = firstCandidate.optJSONObject("content")
                    if (content != null) {
                        val parts = content.optJSONArray("parts")
                        if (parts != null && parts.length() > 0) {
                            return@withContext parts.getJSONObject(0).optString("text", "No response content.")
                        }
                    }
                }
                return@withContext "The AI returned an empty response. Verify your file contents."
            }
        } catch (e: Exception) {
            e.printStackTrace()
            return@withContext "Failed to connect to Gemini API. Error: ${e.localizedMessage}\n\nPlease check your internet connection."
        }
    }
}
