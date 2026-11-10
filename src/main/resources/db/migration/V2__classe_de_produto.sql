-- ---------------------------------------------------------------
-- ADR-013 - Classe de produto e substituicao por marca.
--
-- Um conjunto de GTINs que o consumidor trata como intercambiaveis: mesmo
-- produto, mesma apresentacao, marcas diferentes. "Leite UHT integral 1 L" e
-- uma classe; Betania, Piracanjuba e Damare sao membros.
--
-- NENHUMA view materializada nova. Preco de classe por mercado NAO pode ser
-- pre-calculado, por duas razoes independentes (ADR-013 3.1):
--
--   1. O filtro de idade tem de rodar ANTES da escolha do GTIN mais barato.
--      Materializado, uma marca barata e velha ganharia a disputa e depois
--      seria descartada pelo filtro, levando consigo uma alternativa fresca
--      que atenderia o mercado.
--   2. O conjunto aceito e por requisicao. Um preco de classe calculado sobre
--      4 membros nao vale para quem aceita 2.
--
-- O mesmo vale para a mediana de imputacao (3.2): ela e calculada em tempo de
-- consulta, sobre o conjunto aceito, tomando antes o menor preco por mercado.
-- ---------------------------------------------------------------

CREATE TABLE classe_produto (
    id                   SMALLSERIAL   PRIMARY KEY,
    slug                 TEXT          NOT NULL UNIQUE,
    rotulo               TEXT          NOT NULL,
    unidade_medida       TEXT          NOT NULL,
    quantidade_embalagem NUMERIC(10,3) NOT NULL,
    criado_em            TIMESTAMPTZ   NOT NULL DEFAULT now()
);

-- Nulo e permitido de proposito: um GTIN sem classe continua funcionando no
-- modo por SKU. E o que mantem os registros de 22/09 validos e permite rodar
-- os dois modos sobre a mesma base, que e o experimento da ADR-013 9.
ALTER TABLE produto ADD COLUMN classe_id SMALLINT REFERENCES classe_produto (id);
CREATE INDEX idx_produto_classe ON produto (classe_id);

-- ---------------------------------------------------------------
-- Violacoes do invariante de substituibilidade (ADR-013 2.3).
--
-- Todo GTIN de uma classe tem de ter a MESMA unidade de medida e a MESMA
-- quantidade de embalagem da classe. Uma manteiga de 500 g na classe de 200 g
-- obrigaria a comparar preco por massa, reabrindo o Achado 40.
--
-- ATENCAO - esta view compara a apresentacao TRANSCRITA POR GTIN, nao a
-- unidade da nota. `produto.unidade_medida` nasce da coluna `unidade` da
-- NFC-e, que vale `UN` em todas as 746 observacoes do censo de 30/09, e
-- `quantidade_embalagem` nascia sempre NULL. Sao conceitos diferentes: `UN` e
-- unidade de VENDA, `KG` e unidade de MEDIDA do conteudo. Comparar a unidade da
-- nota contra a da classe faria esta view listar 100% dos produtos
-- classificados e a carga recusar sempre.
--
-- Quem passou a preencher os dois campos e a carga de `produto-classe.csv`, a
-- partir da coluna `apresentacao` de cada GTIN ("pote 200 g com sal" -> G,
-- 200.000). Como a transcricao e POR GTIN e independente da classe, a
-- comparacao faz trabalho de verdade: um GTIN de 500 g posto numa classe de
-- 200 g aparece aqui e derruba a carga.
--
-- GTIN cuja descricao nao declara gramatura nao entra em classe nenhuma
-- (classe_id fica nulo) em vez de entrar com campos nulos. Apresentacao nao
-- confirmada e exatamente o risco que a 2.3 existe para barrar.
-- ---------------------------------------------------------------
CREATE VIEW classe_inconsistente AS
SELECT c.slug,
       p.gtin,
       p.unidade_medida       AS unidade_do_produto,
       c.unidade_medida       AS unidade_da_classe,
       p.quantidade_embalagem AS quantidade_do_produto,
       c.quantidade_embalagem AS quantidade_da_classe
FROM produto p
JOIN classe_produto c ON c.id = p.classe_id
WHERE p.unidade_medida       IS DISTINCT FROM c.unidade_medida
   OR p.quantidade_embalagem IS DISTINCT FROM c.quantidade_embalagem;
