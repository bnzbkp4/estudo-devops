package br.com.estudo.backend;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

// Testa so a camada web: o repositorio e simulado
@WebMvcTest(MensagemController.class)
class MensagemControllerTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private MensagemRepository repositorio;

    @Test
    void deveResponderComMensagemEVersao() throws Exception {
        when(repositorio.ultimoTexto()).thenReturn("Ola do teste!");

        mvc.perform(get("/api/mensagem"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mensagem").value("Ola do teste!"))
                .andExpect(jsonPath("$.versao").value("local"));
    }
}
