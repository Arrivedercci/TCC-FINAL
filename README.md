# Mercador

Recomendacao multicriterio de mercados a partir de uma lista de compras.
TCC - foco no algoritmo de decisao.

> Arquitetura, ADRs, analise da fonte e o pedido a SEFAZ estao no projeto
> **Mercador** no Claude, nao neste repositorio.

---

## O que o sistema faz

Dada uma lista de compras e a localizacao do usuario, ranqueia mercados
ponderando **preco da cesta**, **distancia** e **completude**.

```
Score(m) = w_dist  * Distancia_norm(m)
         + w_preco * Preco_norm(m)
         + w_compl * (1 - Completude_norm(m))
```

Menor score e melhor. O `1 -` da completude nao e detalhe: preco e distancia sao
criterios de custo, completude e de beneficio. Sem a inversao, um mercado mais
completo ficaria pior colocado.

---

## Estado atual

**Motor de recomendacao**

- Pontuacao ponderada com normalizacao min-max e aparo de outliers
- Piso de completude (sem ele, um mercado com 0% da lista vence por ser barato e perto)
- Imputacao de faltantes ao preco mediano regional
- Baselines de comparacao (`CheapestBaseline`, `NearestBaseline`)

**Ingestao**

- `PriceSourcePort` com dois adapters: `PrecoDaHoraAdapter` e `CsvSeedAdapter`
- Saneamento na fronteira, com contabilidade de descartes
- Job Spring Batch: grade de varredura, rate limiting, retry, skip e retomada
- Diario de execucao em `execucao_coleta`

**Persistencia**

- PostGIS + pg_trgm; views materializadas de preco vigente, descricao canonica
  e mediana regional
- Escrita em lote com upsert; leitura em JPA

**Falta:** API REST, adapter OSRM, montagem de candidatos a partir do banco.

---

## Rodando

Requisitos: **JDK 21**, **Maven 3.9+**, **Docker**.

```bash
docker compose up -d db
mvn test                 # nao precisa de banco nem de rede
mvn spring-boot:run
```

Disparar a coleta (usa o `CsvSeedAdapter` enquanto a fonte real estiver desligada):

```bash
mvn spring-boot:run -Dspring-boot.run.arguments=--spring.batch.job.name=coletaPrecos
```

O job registra no arranque quantas consultas o plano tem e quanto deve durar.
Com Salvador inteira, raio de 3 km e 10 termos: **72 pontos x 10 x 4 paginas =
2.880 consultas, ~0,8 h** a 1 req/s. Aumentar o raio para 5 km derruba para 30
pontos e ~0,3 h, ao custo de mais chance de bater no teto de ~100 registros por
consulta.

### OSRM - distancia de rota (opcional)

Distancia em linha reta e invalida em Salvador: a cidade e uma peninsula
cercada de agua, e um mercado na Ilha de Itaparica aparece a 14 km em linha reta
quando na pratica exige um ferry.

```bash
mkdir -p osrm-data && cd osrm-data
curl -O https://download.geofabrik.de/south-america/brazil/nordeste-latest.osm.pbf

docker run -t -v "${PWD}:/data" ghcr.io/project-osrm/osrm-backend \
  osrm-extract -p /opt/car.lua /data/nordeste-latest.osm.pbf
docker run -t -v "${PWD}:/data" ghcr.io/project-osrm/osrm-backend \
  osrm-partition /data/nordeste-latest.osrm
docker run -t -v "${PWD}:/data" ghcr.io/project-osrm/osrm-backend \
  osrm-customize /data/nordeste-latest.osrm

cd .. && docker compose --profile routing up -d osrm
```

Depois, ligue `mercador.osrm.habilitado: true`.

---

## ATENCAO - coleta de dados

O adapter do Preco da Hora vem **desligado**
(`mercador.fonte.preco-da-hora.habilitado: false`) e deve permanecer assim ate
haver autorizacao da SEFAZ-BA.

Os termos de uso da plataforma proibem reverter engenharia, limitam o acesso a
uso pessoal e nao comercial, e vedam reproduzir qualquer porcao do servico. Nao
ha ressalva academica. O pedido formal esta redigido na documentacao do projeto.

Com o adapter desligado, o `FonteConfig` cai automaticamente no `CsvSeedAdapter`
e o sistema continua inteiro - ingestao, motor e experimentos rodam sobre a base
calibrada.

---

## Estrutura

```
src/main/java/br/mercador/
├── basket/domain/            lista de compras
├── catalog/persistence/      produtos (JPA + busca por trigrama)
├── merchant/persistence/     estabelecimentos (JPA + consulta espacial)
├── pricing/persistence/      observacoes, projecoes materializadas
├── ingestion/
│   ├── PriceSourcePort       a porta que isola a fonte
│   ├── adapter/              PrecoDaHora (producao) e CsvSeed (offline)
│   ├── grid/                 grade de varredura, Haversine
│   ├── batch/                job de coleta
│   └── persistence/          escrita em lote (upsert)
├── recommendation/domain/    O MOTOR - dominio puro, sem Spring
└── api/                      controllers REST (a fazer)
```

`recommendation.domain` nao importa Spring, JPA, Hibernate nem Jackson. Isso e
verificado por `ArquiteturaTest` e quebra o build se violado.
