package br.com.estudo.backend;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class MensagemController {

    private final String versao;

    public MensagemController(@Value("${app.versao}") String versao) {
        this.versao = versao;
    }

    public record Mensagem(String mensagem, String versao) {
    }

    @GetMapping("/api/mensagem")
    public Mensagem mensagem() {
        return new Mensagem("Ola do backend!", versao);
    }
}
