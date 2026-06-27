package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.db.ChatMessageEntity
import com.example.data.db.CoachingDatabase
import com.example.data.db.GoalEntity
import com.example.data.model.Coach
import com.example.data.model.CoachRegistry
import com.example.data.repository.CoachingRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class CoachingViewModel(application: Application) : AndroidViewModel(application) {

    private val db = CoachingDatabase.getDatabase(application)
    private val repository = CoachingRepository(db.chatDao(), db.goalDao())

    // Currently selected Coach ID
    private val _selectedCoachId = MutableStateFlow(CoachRegistry.coaches.first().id)
    val selectedCoachId: StateFlow<String> = _selectedCoachId.asStateFlow()

    // Selected Coach Model
    val selectedCoach: StateFlow<Coach> = _selectedCoachId
        .map { id -> CoachRegistry.getCoachById(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CoachRegistry.coaches.first())

    // Messages flow for selected coach
    val messages: StateFlow<List<ChatMessageEntity>> = _selectedCoachId
        .flatMapLatest { coachId -> repository.getMessagesForCoach(coachId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Goals flow for selected coach
    val goals: StateFlow<List<GoalEntity>> = _selectedCoachId
        .flatMapLatest { coachId -> repository.getGoalsForCoach(coachId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Input message state
    private val _inputText = MutableStateFlow("")
    val inputText: StateFlow<String> = _inputText.asStateFlow()

    // Loading states
    private val _isGenerating = MutableStateFlow(false)
    val isGenerating: StateFlow<Boolean> = _isGenerating.asStateFlow()

    private val _isExtractingGoals = MutableStateFlow(false)
    val isExtractingGoals: StateFlow<Boolean> = _isExtractingGoals.asStateFlow()

    init {
        // Seed initial greeting if messages are empty for each coach
        viewModelScope.launch {
            for (coach in CoachRegistry.coaches) {
                repository.getMessagesForCoach(coach.id).first().let { msgs ->
                    if (msgs.isEmpty()) {
                        repository.saveMessage(coach.id, "coach", coach.initialGreeting)
                    }
                }
            }
        }
    }

    fun selectCoach(coachId: String) {
        _selectedCoachId.value = coachId
    }

    fun updateInputText(text: String) {
        _inputText.value = text
    }

    fun sendMessage() {
        val text = _inputText.value.trim()
        if (text.isEmpty() || _isGenerating.value) return

        val coachId = _selectedCoachId.value
        val coach = CoachRegistry.getCoachById(coachId)

        viewModelScope.launch {
            // 1. Save user message to database
            repository.saveMessage(coachId, "user", text)
            _inputText.value = ""

            // 2. Set loading state
            _isGenerating.value = true

            // 3. Fetch latest chat history for this coach context
            val currentHistory = repository.getMessagesForCoach(coachId).first()

            // 4. Request Gemini AI response
            val responseText = repository.getCoachResponse(coach, currentHistory)

            // 5. Save coach response to database
            repository.saveMessage(coachId, "coach", responseText)

            _isGenerating.value = false
        }
    }

    fun addGoal(title: String) {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            repository.insertGoal(_selectedCoachId.value, trimmed)
        }
    }

    fun toggleGoalCompletion(goal: GoalEntity) {
        viewModelScope.launch {
            repository.updateGoal(goal.copy(isCompleted = !goal.isCompleted))
        }
    }

    fun deleteGoal(goal: GoalEntity) {
        viewModelScope.launch {
            repository.deleteGoal(goal)
        }
    }

    fun generateActionItems() {
        if (_isExtractingGoals.value) return
        val coachId = _selectedCoachId.value
        val coach = CoachRegistry.getCoachById(coachId)

        viewModelScope.launch {
            _isExtractingGoals.value = true
            val history = repository.getMessagesForCoach(coachId).first()
            val suggested = repository.suggestActionItemsFromChat(coach, history)
            for (item in suggested) {
                repository.insertGoal(coachId, item)
            }
            _isExtractingGoals.value = false
        }
    }

    fun resetSession() {
        val coachId = _selectedCoachId.value
        val coach = CoachRegistry.getCoachById(coachId)
        viewModelScope.launch {
            repository.clearMessagesForCoach(coachId)
            repository.clearGoalsForCoach(coachId)
            // Re-seed greeting
            repository.saveMessage(coachId, "coach", coach.initialGreeting)
        }
    }
}
