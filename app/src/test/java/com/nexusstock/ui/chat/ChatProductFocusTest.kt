package com.nexusstock.ui.chat

import com.nexusstock.bot.FakeRepository
import com.nexusstock.bot.NexusBot
import com.nexusstock.bot.RuleBasedNexus
import com.nexusstock.data.model.Product
import com.nexusstock.data.model.Sender
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatProductFocusTest {
    private val viewModel = ChatViewModel(NexusBot(ai = null, local = RuleBasedNexus(FakeRepository())))
    private val tornillos = Product(id = 1, name = "Tornillos", quantity = 12, minStock = 5)

    @Test
    fun abrirConProductoLoDejaEnContextoYLoResume() {
        viewModel.onInputChange("texto a medias")
        viewModel.focusProduct(tornillos)

        val state = viewModel.uiState.value
        assertEquals(tornillos, state.focusedProduct)
        assertEquals("", state.input)
        val last = state.messages.last()
        assertEquals(Sender.NEXUS, last.sender)
        assertTrue(last.text.contains("**Tornillos**"))
        assertTrue(last.text.contains("12 uds."))
    }

    @Test
    fun quitarElProductoVuelveAlChatNormal() {
        viewModel.focusProduct(tornillos)
        viewModel.clearFocusedProduct()

        assertNull(viewModel.uiState.value.focusedProduct)
    }
}
