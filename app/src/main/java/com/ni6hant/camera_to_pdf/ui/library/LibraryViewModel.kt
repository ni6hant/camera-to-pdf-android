package com.ni6hant.camera_to_pdf.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ni6hant.camera_to_pdf.core.model.Document
import com.ni6hant.camera_to_pdf.data.repository.DocumentRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class LibraryViewModel(
    private val repository: DocumentRepository
) : ViewModel() {

    val documents: StateFlow<List<Document>> = repository.observeDocuments()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun rename(id: String, title: String) {
        viewModelScope.launch { repository.renameDocument(id, title) }
    }

    fun delete(id: String) {
        viewModelScope.launch { repository.deleteDocument(id) }
    }
}
