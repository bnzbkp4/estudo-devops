CREATE TABLE mensagem (
    id    BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    texto VARCHAR(200) NOT NULL
);

INSERT INTO mensagem (texto) VALUES ('Ola do banco de dados!');
