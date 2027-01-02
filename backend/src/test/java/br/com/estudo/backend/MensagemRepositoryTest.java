package br.com.estudo.backend;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

// Sobe um PostgreSQL temporario, aplica as migracoes e consulta de verdade
@SpringBootTest
@Testcontainers
class MensagemRepositoryTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer banco = new PostgreSQLContainer("postgres:18-alpine");

    @Autowired
    private MensagemRepository repositorio;

    @Test
    void deveLerAMensagemCriadaPelaMigracao() {
        assertEquals("Ola do banco de dados!", repositorio.ultimoTexto());
    }
}
