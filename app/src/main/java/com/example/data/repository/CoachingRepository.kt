package com.example.data.repository

import com.example.BuildConfig
import com.example.data.api.Content
import com.example.data.api.GenerateContentRequest
import com.example.data.api.GeminiApiClient
import com.example.data.api.Part
import com.example.data.db.ChatDao
import com.example.data.db.ChatMessageEntity
import com.example.data.db.GoalDao
import com.example.data.db.GoalEntity
import com.example.data.model.Coach
import kotlinx.coroutines.flow.Flow
import java.io.IOException

class CoachingRepository(
    private val chatDao: ChatDao,
    private val goalDao: GoalDao
) {
    fun getMessagesForCoach(coachId: String): Flow<List<ChatMessageEntity>> {
        return chatDao.getMessagesForCoach(coachId)
    }

    suspend fun saveMessage(coachId: String, sender: String, text: String) {
        chatDao.insertMessage(
            ChatMessageEntity(
                coachId = coachId,
                sender = sender,
                text = text
            )
        )
    }

    suspend fun clearMessagesForCoach(coachId: String) {
        chatDao.clearMessagesForCoach(coachId)
    }

    fun getGoalsForCoach(coachId: String): Flow<List<GoalEntity>> {
        return goalDao.getGoalsForCoach(coachId)
    }

    suspend fun insertGoal(coachId: String, title: String) {
        goalDao.insertGoal(
            GoalEntity(
                coachId = coachId,
                title = title,
                isCompleted = false
            )
        )
    }

    suspend fun updateGoal(goal: GoalEntity) {
        goalDao.updateGoal(goal)
    }

    suspend fun deleteGoal(goal: GoalEntity) {
        goalDao.deleteGoal(goal)
    }

    suspend fun clearGoalsForCoach(coachId: String) {
        goalDao.clearGoalsForCoach(coachId)
    }

    /**
     * Call Gemini to get a coach response based on system prompt and history.
     */
    suspend fun getCoachResponse(coach: Coach, history: List<ChatMessageEntity>): String {
        val apiKey = BuildConfig.GEMINI_API_KEY
        if (apiKey.isEmpty() || apiKey == "MY_GEMINI_API_KEY") {
            return "API Key is not configured. Please add your GEMINI_API_KEY in the AI Studio Secrets panel."
        }

        // Map local chat history to Gemini request formats
        val geminiContents = history.map { msg ->
            Content(
                parts = listOf(Part(text = msg.text)),
                role = if (msg.sender == "user") "user" else "model"
            )
        }

        val systemInstruction = Content(
            parts = listOf(Part(text = coach.systemPrompt))
        )

        val request = GenerateContentRequest(
            contents = geminiContents,
            systemInstruction = systemInstruction
        )

        return try {
            val response = GeminiApiClient.service.generateContent(apiKey, request)
            response.candidates?.firstOrNull()?.content?.parts?.firstOrNull()?.text
                ?: "I apologize, but I couldn't formulate a response. Could you try rephrasing that?"
        } catch (e: IOException) {
            "Network error: Unable to reach the coaching server. Please check your internet connection."
        } catch (e: Exception) {
            "An error occurred: ${e.localizedMessage ?: "Unknown error"}"
        }
    }

    /**
     * Ask Gemini to read the latest conversations and output 2-3 specific, actionable goals.
     */
    suspend fun suggestActionItemsFromChat(coach: Coach, history: List<ChatMessageEntity>): List<String> {
        val apiKey = BuildConfig.GEMINI_API_KEY
        if (apiKey.isEmpty() || apiKey == "MY_GEMINI_API_KEY" || history.isEmpty()) {
            return emptyList()
        }

        val conversationText = history.joinToString("\n") { "${it.sender.uppercase()}: ${it.text}" }

        val systemPrompt = """
            You are an action item extraction assistant. 
            Analyze the following conversation between the user and their coach (${coach.name}). 
            Extract exactly 1 to 3 highly specific, short, actionable goals or tasks for the user (each must be under 60 characters).
            Output ONLY the raw goals, one per line. Do NOT include numbers, bullet points, introductory text, or concluding text. Just the raw items.
        """.trimIndent()

        val request = GenerateContentRequest(
            contents = listOf(
                Content(parts = listOf(Part(text = "Here is the conversation:\n$conversationText")))
            ),
            systemInstruction = Content(parts = listOf(Part(text = systemPrompt)))
        )

        return try {
            val response = GeminiApiClient.service.generateContent(apiKey, request)
            val responseText = response.candidates?.firstOrNull()?.content?.parts?.firstOrNull()?.text ?: ""
            responseText.lines()
                .map { it.trim().removePrefix("-").removePrefix("*").trim() }
                .filter { it.isNotEmpty() && it.length > 3 }
                .take(3)
        } catch (e: Exception) {
            emptyList()
        }
    }
}
