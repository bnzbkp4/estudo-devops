package br.com.estudo.backend;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class MensagemController {

    private final MensagemRepository repositorio;
    private final String versao;

    public MensagemController(MensagemRepository repositorio, @Value("${app.versao}") String versao) {
        this.repositorio = repositorio;
        this.versao = versao;
    }

    public record Mensagem(String mensagem, String versao) {
    }

    @GetMapping("/api/mensagem")
    public Mensagem mensagem() {
        return new Mensagem(repositorio.ultimoTexto(), versao);
    }
}
