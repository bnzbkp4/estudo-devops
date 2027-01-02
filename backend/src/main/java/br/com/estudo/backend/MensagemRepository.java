package br.com.estudo.backend;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class MensagemRepository {

    private final JdbcClient jdbc;

    public MensagemRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public String ultimoTexto() {
        return jdbc.sql("SELECT texto FROM mensagem ORDER BY id DESC LIMIT 1")
                .query(String.class)
                .single();
    }
}
