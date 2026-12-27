package br.com.estudo.backend;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(MensagemController.class)
class MensagemControllerTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void deveResponderComMensagemEVersao() throws Exception {
        mvc.perform(get("/api/mensagem"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mensagem").value("Ola do backend!"))
                .andExpect(jsonPath("$.versao").value("local"));
    }
}
