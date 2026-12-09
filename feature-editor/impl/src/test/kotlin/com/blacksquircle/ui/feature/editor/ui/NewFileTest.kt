/*
 * Copyright Squircle CE contributors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.blacksquircle.ui.feature.editor.ui

import android.net.Uri
import com.blacksquircle.ui.core.mvi.ViewEvent
import com.blacksquircle.ui.core.provider.resources.StringProvider
import com.blacksquircle.ui.core.provider.typeface.TypefaceProvider
import com.blacksquircle.ui.core.settings.SettingsManager
import com.blacksquircle.ui.feature.editor.api.interactor.EditorInteractor
import com.blacksquircle.ui.feature.editor.createDocument
import com.blacksquircle.ui.feature.editor.domain.interactor.LanguageInteractor
import com.blacksquircle.ui.feature.editor.domain.repository.DocumentRepository
import com.blacksquircle.ui.feature.editor.ui.editor.EditorViewEvent
import com.blacksquircle.ui.feature.editor.ui.editor.EditorViewModel
import com.blacksquircle.ui.feature.fonts.api.interactor.FontsInteractor
import com.blacksquircle.ui.feature.git.api.interactor.GitInteractor
import com.blacksquircle.ui.feature.shortcuts.api.interactor.ShortcutsInteractor
import com.blacksquircle.ui.feature.terminal.api.interactor.TerminalInteractor
import com.blacksquircle.ui.navigation.api.Navigator
import com.blacksquircle.ui.test.rule.MainDispatcherRule
import com.blacksquircle.ui.test.rule.TimberConsoleRule
import io.github.rosemoe.sora.text.Content
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class NewFileTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @get:Rule
    val timberConsoleRule = TimberConsoleRule()

    private val stringProvider = mockk<StringProvider>(relaxed = true)
    private val settingsManager = mockk<SettingsManager>(relaxed = true)
    private val documentRepository = mockk<DocumentRepository>(relaxed = true)
    private val editorInteractor = mockk<EditorInteractor>(relaxed = true)
    private val fontsInteractor = mockk<FontsInteractor>(relaxed = true)
    private val gitInteractor = mockk<GitInteractor>(relaxed = true)
    private val shortcutsInteractor = mockk<ShortcutsInteractor>(relaxed = true)
    private val terminalInteractor = mockk<TerminalInteractor>(relaxed = true)
    private val languageInteractor = mockk<LanguageInteractor>(relaxed = true)
    private val navigator = mockk<Navigator>(relaxed = true)

    @Before
    fun setup() {
        mockkObject(TypefaceProvider)
        every { TypefaceProvider.DEFAULT } returns mockk()
        coEvery { documentRepository.loadDocuments() } returns emptyList()
        coEvery { editorInteractor.eventBus } returns mockk(relaxed = true)
    }

    @Test
    fun `When clicking new Then open untitled tab without asking for location`() = runTest {
        // Given
        val document = createDocument(uuid = "1", fileName = "", position = 0, modified = true)
            .copy(isNew = true)
        coEvery { documentRepository.createDocument(0) } returns document
        coEvery { documentRepository.loadDocument(document) } returns Content()

        // When
        val viewModel = createViewModel()
        viewModel.onNewFileClicked()
        advanceUntilIdle()

        // Then
        val documents = viewModel.viewState.value.documents
        assertEquals(1, documents.size)
        assertEquals(document, documents[0].document)
        assertEquals(0, viewModel.viewState.value.selectedDocument)
    }

    @Test
    fun `When saving a new file Then ask for the destination once`() = runTest {
        // Given
        val document = createDocument(uuid = "1", fileName = "", position = 0, modified = true)
            .copy(isNew = true)
        coEvery { documentRepository.createDocument(0) } returns document
        coEvery { documentRepository.loadDocument(document) } returns Content()
        every { stringProvider.getString(any()) } returns "untitled"

        // When
        val viewModel = createViewModel()
        viewModel.onNewFileClicked()
        advanceUntilIdle()
        viewModel.onSaveFileClicked()
        advanceUntilIdle()

        // Then
        coVerify(exactly = 0) { documentRepository.saveDocument(any(), any()) }
        coVerify(exactly = 0) { documentRepository.saveExternal(any(), any(), any()) }
        val event = viewModel.viewEvent.first {
            it !is ViewEvent.Toast && it !is EditorViewEvent.ScrollToEnd
        }
        assertEquals(
            EditorViewEvent.SaveAsFileContract(fileName = "untitled"),
            event,
        )
    }

    @Test
    fun `When saving as a new file Then bind the destination and save`() = runTest {
        // Given
        val document = createDocument(uuid = "1", fileName = "", position = 0, modified = true)
            .copy(isNew = true)
        val destination = createDocument(uuid = "2", fileName = "notes.txt", position = 0)
        coEvery { documentRepository.createDocument(0) } returns document
        coEvery { documentRepository.loadDocument(document) } returns Content()
        coEvery { documentRepository.attachDestination(document, any()) } returns destination
        every { stringProvider.getString(any()) } returns "Saved"

        // When
        val viewModel = createViewModel()
        viewModel.onNewFileClicked()
        advanceUntilIdle()
        viewModel.onSaveFileSelected(mockk<Uri>(relaxed = true))
        advanceUntilIdle()

        // Then
        coVerify(exactly = 1) { documentRepository.saveExternal(document, any(), any()) }
        coVerify(exactly = 1) { documentRepository.attachDestination(document, any()) }
        val documents = viewModel.viewState.value.documents
        assertEquals(destination, documents[0].document)
    }

    @Test
    fun `When saving an existing file Then save directly`() = runTest {
        // Given
        val document = createDocument(uuid = "1", fileName = "file.txt", position = 0, modified = true)
        coEvery { documentRepository.loadDocuments() } returns listOf(document)
        coEvery { documentRepository.loadDocument(document) } returns Content()
        every { settingsManager.selectedUuid } returns document.uuid
        every { stringProvider.getString(any()) } returns "Saved"

        // When
        val viewModel = createViewModel()
        advanceUntilIdle()
        viewModel.onSaveFileClicked()
        advanceUntilIdle()

        // Then
        coVerify(exactly = 1) { documentRepository.saveDocument(any(), any()) }
        coVerify(exactly = 0) { documentRepository.saveExternal(any(), any(), any()) }
    }

    @Test
    fun `When opening a new file Then emit scroll to end`() = runTest {
        // Given
        val document = createDocument(uuid = "1", fileName = "", position = 0, modified = true)
            .copy(isNew = true)
        coEvery { documentRepository.createDocument(0) } returns document
        coEvery { documentRepository.loadDocument(document) } returns Content()

        // When
        val viewModel = createViewModel()
        viewModel.onNewFileClicked()
        advanceUntilIdle()

        // Then
        assertEquals(EditorViewEvent.ScrollToEnd, viewModel.viewEvent.first())
    }

    private fun createViewModel(): EditorViewModel {
        return EditorViewModel(
            stringProvider = stringProvider,
            settingsManager = settingsManager,
            documentRepository = documentRepository,
            editorInteractor = editorInteractor,
            fontsInteractor = fontsInteractor,
            gitInteractor = gitInteractor,
            shortcutsInteractor = shortcutsInteractor,
            terminalInteractor = terminalInteractor,
            languageInteractor = languageInteractor,
            navigator = navigator
        )
    }
}