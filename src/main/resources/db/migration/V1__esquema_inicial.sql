-- Mercador - esquema inicial
-- ADR-001, ADR-003, ADR-009, ADR-011

CREATE EXTENSION IF NOT EXISTS postgis;
CREATE EXTENSION IF NOT EXISTS pg_trgm;

-- ---------------------------------------------------------------
-- Catalogo
-- Somente produtos COM GTIN entram aqui: produtos sem GTIN tem
-- codigo local a loja (CNPJ + sequencial) e nao sao comparaveis.
-- ---------------------------------------------------------------
CREATE TABLE produto (
    gtin                 BIGINT      PRIMARY KEY,
    descricao_canonica   TEXT        NOT NULL,
    marca                TEXT,
    unidade_medida       TEXT,
    quantidade_embalagem NUMERIC(10,3),
    ncm                  INTEGER,
    categoria            TEXT,
    criado_em            TIMESTAMPTZ NOT NULL DEFAULT now(),
    atualizado_em        TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_produto_descricao_trgm
    ON produto USING GIN (descricao_canonica gin_trgm_ops);
CREATE INDEX idx_produto_categoria ON produto (categoria);

-- ---------------------------------------------------------------
-- Estabelecimentos
--
-- latitude/longitude sao as colunas de verdade; `localizacao` e
-- DERIVADA por coluna gerada. Assim o JPA nunca toca em tipo espacial
-- (zero atrito de mapeamento) e o PostGIS continua indexando.
-- ---------------------------------------------------------------
-- VARCHAR e nao CHAR: em Postgres, CHAR(n) preenche com espacos a direita.
-- Um CNPJ gravado com 13 caracteres voltaria com um espaco no fim e nunca
-- casaria na juncao. VARCHAR(n) da o limite de tamanho sem o preenchimento.
CREATE TABLE estabelecimento (
    cnpj           VARCHAR(14)      PRIMARY KEY,
    nome_fantasia  TEXT             NOT NULL,
    logradouro     TEXT,
    numero         TEXT,
    bairro         TEXT,
    cep            VARCHAR(8),
    municipio      TEXT,
    municipio_ibge INTEGER          NOT NULL,
    uf             VARCHAR(2)       NOT NULL,
    latitude       DOUBLE PRECISION NOT NULL,
    longitude      DOUBLE PRECISION NOT NULL,
    -- `tentativa` da fonte: dificuldade de geocodificacao.
    confianca_geo  NUMERIC(3,1),
    criado_em      TIMESTAMPTZ      NOT NULL DEFAULT now(),
    atualizado_em  TIMESTAMPTZ      NOT NULL DEFAULT now(),

    localizacao geometry(Point, 4326) GENERATED ALWAYS AS (
        ST_SetSRID(ST_MakePoint(longitude, latitude), 4326)
    ) STORED
);

-- Indice de expressao sobre o cast para geography: e o que faz o
-- ST_DWithin em metros usar indice no pre-filtro do ADR-009.
CREATE INDEX idx_estabelecimento_geo
    ON estabelecimento USING GIST ((localizacao::geography));
-- Pre-filtro por municipio: elimina o caso Itaparica a custo zero.
CREATE INDEX idx_estabelecimento_municipio
    ON estabelecimento (municipio_ibge);

-- ---------------------------------------------------------------
-- Observacoes de preco - log append-only (ADR-003)
-- ---------------------------------------------------------------
CREATE TABLE observacao_preco (
    id              BIGSERIAL     PRIMARY KEY,
    gtin            BIGINT        NOT NULL REFERENCES produto (gtin),
    cnpj            VARCHAR(14)   NOT NULL REFERENCES estabelecimento (cnpj),
    valor           NUMERIC(12,2) NOT NULL CHECK (valor > 0),
    data_venda      TIMESTAMPTZ   NOT NULL,
    coletado_em     TIMESTAMPTZ   NOT NULL,
    descricao_bruta TEXT,
    unidade_bruta   TEXT,
    fonte           TEXT          NOT NULL,
    -- cod_nfce da fonte: chave natural de deduplicacao entre paginas
    -- e entre ciclos. A base muda durante a paginacao, entao duas
    -- paginas da mesma consulta nao sao um snapshot consistente.
    chave_origem    TEXT
);

CREATE UNIQUE INDEX uq_observacao_origem
    ON observacao_preco (chave_origem, gtin, cnpj)
    WHERE chave_origem IS NOT NULL;

CREATE INDEX idx_observacao_gtin_cnpj_data
    ON observacao_preco (gtin, cnpj, data_venda DESC);
CREATE INDEX idx_observacao_data_venda
    ON observacao_preco (data_venda DESC);

-- ---------------------------------------------------------------
-- Diario da coleta (ADR-011)
-- Registros descartados somem silenciosamente no adapter. Sem esta
-- tabela, uma queda de qualidade da fonte passa despercebida.
-- ---------------------------------------------------------------
CREATE TABLE execucao_coleta (
    id                    BIGSERIAL   PRIMARY KEY,
    iniciada_em           TIMESTAMPTZ NOT NULL,
    finalizada_em         TIMESTAMPTZ,
    fonte                 TEXT        NOT NULL,
    consultas_executadas  INTEGER     NOT NULL DEFAULT 0,
    consultas_com_erro    INTEGER     NOT NULL DEFAULT 0,
    registros_recebidos   INTEGER     NOT NULL DEFAULT 0,
    descartados_sem_gtin  INTEGER     NOT NULL DEFAULT 0,
    descartados_geo       INTEGER     NOT NULL DEFAULT 0,
    observacoes_gravadas  INTEGER     NOT NULL DEFAULT 0,
    observacoes_duplicadas INTEGER    NOT NULL DEFAULT 0
);

-- ---------------------------------------------------------------
-- Preco vigente - projecao derivada
-- Idade SEMPRE a partir de data_venda; o campo timeSpan da fonte
-- descarta o componente de dias e nao e persistido.
-- ---------------------------------------------------------------
CREATE MATERIALIZED VIEW preco_vigente AS
SELECT DISTINCT ON (o.gtin, o.cnpj)
       o.gtin,
       o.cnpj,
       o.valor,
       o.data_venda,
       EXTRACT(EPOCH FROM (now() - o.data_venda)) / 3600.0 AS idade_horas
FROM observacao_preco o
ORDER BY o.gtin, o.cnpj, o.data_venda DESC;

CREATE UNIQUE INDEX uq_preco_vigente ON preco_vigente (gtin, cnpj);
CREATE INDEX idx_preco_vigente_gtin ON preco_vigente (gtin);

-- ---------------------------------------------------------------
-- Descricao canonica por votacao
-- O mesmo GTIN aparece com descricoes diferentes em lojas diferentes.
-- A canonica e a mais frequente; empate pela mais longa.
-- ---------------------------------------------------------------
CREATE MATERIALIZED VIEW descricao_canonica AS
SELECT gtin, descricao_bruta AS descricao, ocorrencias
FROM (
    SELECT o.gtin,
           o.descricao_bruta,
           COUNT(*) AS ocorrencias,
           ROW_NUMBER() OVER (
               PARTITION BY o.gtin
               ORDER BY COUNT(*) DESC, LENGTH(o.descricao_bruta) DESC
           ) AS posicao
    FROM observacao_preco o
    WHERE o.descricao_bruta IS NOT NULL
    GROUP BY o.gtin, o.descricao_bruta
) ranqueado
WHERE posicao = 1;

CREATE UNIQUE INDEX uq_descricao_canonica ON descricao_canonica (gtin);

-- ---------------------------------------------------------------
-- Preco mediano regional - usado na IMPUTACAO de faltantes (ADR-007).
-- Sem isso, um mercado que nao tem o item parece mais barato.
-- ---------------------------------------------------------------
CREATE MATERIALIZED VIEW preco_mediano_regional AS
SELECT pv.gtin,
       PERCENTILE_CONT(0.5) WITHIN GROUP (ORDER BY pv.valor) AS mediana,
       COUNT(*)                                             AS amostras
FROM preco_vigente pv
GROUP BY pv.gtin;

CREATE UNIQUE INDEX uq_preco_mediano ON preco_mediano_regional (gtin);
