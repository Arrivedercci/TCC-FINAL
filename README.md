# Mercador — servidor

Servidor do Mercador, um sistema de apoio à decisão que recomenda mercados em
Salvador a partir de uma lista de compras, com preços de notas fiscais
eletrônicas (NFC-e) publicados pelo Preço da Hora Bahia. Guarda a base de
preços, calcula a recomendação e roda os experimentos do Trabalho de Conclusão
de Curso *Mercador: um sistema de recomendação multicritério de mercados
baseado em preços de NFC-e em Salvador-BA* (Yuri Moreira Cardoso Silva
Vasconcelos, Instituto de Computação, UFBA).

- Aplicativo (Flutter web): https://github.com/Arrivedercci/TCC-FRONT-FINAL
- Aplicativo publicado: https://mercador-front.app.ic.ufba.br
- API publicada: https://mercador.app.ic.ufba.br

A documentação de projeto (ADRs, análise da fonte, pedido à SEFAZ-BA) não está
neste repositório.

---

## O que o sistema faz

Dada uma lista de compras e uma origem, o servidor avalia cada mercado por três
critérios: **custo da cesta**, **distância** e **completude** (a fração dos
itens da lista que o mercado vendeu no período). Eles são agregados por soma
ponderada:

```
S(m) = w_preco · v_preco(m) + w_dist · v_dist(m) + w_compl · completude(m)
```

- `v_preco` e `v_dist` são normalizados por mínimo-máximo como critérios de
  custo (o melhor valor recebe 1), depois de limitar os valores ao
  percentil 95. A completude já está em [0, 1] e entra diretamente.
- Mercados com completude abaixo de 0,5 são excluídos antes da pontuação.
- Um item ausente entra no custo pela **mediana regional** do seu preço, para
  que a loja incompleta não pareça mais barata.
- Numa **classe de produto**, o preço do item é o da marca aceita mais barata
  que o mercado vendeu.
- O aplicativo exibe `100 · S`, maior é melhor, e a decomposição
  `w_j · (1 − v_j)` de quanto cada critério tirou da nota. Internamente, e nos
  arquivos `ranking.csv` dos experimentos, a coluna `score` guarda `1 − S`
  (menor é melhor).

**Pesos.** O vetor padrão vem do *Best-Worst Method* (modelo linear de Rezaei,
2016), a partir das respostas do autor registradas em `ElicitacaoDeReferencia`:
completude 0,644, preço 0,244, distância 0,111, com ξᴸ = 0,089. O usuário pode
substituí-lo respondendo às mesmas comparações no aplicativo
(`POST /api/pesos/bwm`). O servidor sempre devolve o ξᴸ e só sinaliza revisão
quando o critério declarado mais importante não recebe o maior peso: medido
nas 729 combinações possíveis de respostas, o ξᴸ não separa respostas
contraditórias de coerentes.

**Distância.** Geodésica, em linha reta (`HaversineDistancia`). Distância por
rota é trabalho futuro (ver abaixo).

---

## API

| Recurso | Uso |
|---|---|
| `GET /api/produtos` | busca de produtos por termo (trigrama) |
| `GET /api/classes` | busca de classes de produto e suas marcas |
| `GET /api/origens` | bairros oferecidos como origem (mediana das coordenadas dos mercados do bairro) |
| `POST /api/pesos/bwm` | pesos e ξᴸ a partir das comparações do BWM |
| `POST /api/recomendacoes` | ranking de mercados para uma lista e uma origem |

A documentação interativa fica em `/swagger-ui.html`. As coordenadas do usuário
são usadas só durante a requisição e não são gravadas em banco nem em log
(LGPD, ADR-008).

---

## Rodando

Requisitos: **JDK 21**, **Maven 3.9+** e **Docker**.

```bash
docker compose up -d db
mvn spring-boot:run -Dspring-boot.run.profiles=carga,carga-censo-nov   # carrega o levantamento de 10/11/2026
mvn spring-boot:run
```

Testes:

```bash
mvn test
```

Os testes de unidade não precisam de banco nem de rede. Os de integração
(`CensoNovIntegracaoTest`, `ClasseDeProdutoIntegracaoTest`,
`PersistenciaIntegracaoTest`) sobem um PostgreSQL real com Testcontainers e
precisam do Docker em execução. `ArquiteturaTest` (ArchUnit) quebra o build se
o domínio da recomendação importar Spring, JPA, Hibernate ou Jackson.

### Parâmetros principais (`application.yml`, prefixo `mercador.recomendacao`)

| Parâmetro | Valor | Efeito |
|---|---|---|
| `completude-minima` | 0,5 | piso de completude; 0,0 desativa |
| `percentil-corte` | 0,95 | limite de outliers antes do mínimo-máximo; 1,0 desativa |
| `max-candidatos` | 500 | teto de mercados devolvidos pelo filtro geográfico. Era 50 até 09/12/2026: como o corte vem antes do piso, 50 funcionava como filtro de distância |
| `raio-busca-km-padrao` | 10 | raio de busca quando a requisição não informa |
| `idade-maxima-horas` | 2160 | observações mais velhas que isso (90 dias) são tratadas como ausentes |

**Atenção ao prazo da base.** A idade das observações é calculada com `now()`
no refresh da view `preco_vigente`. As vendas do levantamento ocorreram entre 7
e 10/11/2026, então a partir de fevereiro de 2027 elas passam do limite de 90
dias e o ranking fica vazio, sem erro no log. Para usar ou reproduzir depois
disso, aumente o limite pela variável de ambiente
`MERCADOR_IDADE_MAXIMA_HORAS`.

---

## Reproduzindo os experimentos do artigo

Todos rodam sobre o levantamento de 10/11/2026 (1.027 observações, 130 lojas),
carregado num banco sozinho. Cada experimento grava os artefatos e a
configuração usada em `resultados/`, e se recusa a sobrescrever artefatos de
outra configuração. Os perfis de experimento usam raio de 3 km e
`max-candidatos: 500`, para que todas as 130 lojas entrem como candidatas.

```bash
docker compose down -v && docker compose up -d
mvn spring-boot:run -Dspring-boot.run.profiles=carga,carga-censo-nov

# 1. Substituição de marcas (SKU x duas marcas x classe cheia) — Seção 5.2, Tabela 5
mvn spring-boot:run -Dspring-boot.run.profiles=experimento
#    -> resultados/experimento-classe-10nov/  (tabela.md, ranking.csv, empates.csv, ...)

# 2. Método de ponderação, SMAA e verificação por programação linear — Seção 5.3, Tabela 6
#    (consome o ranking do passo 1)
mvn spring-boot:run -Dspring-boot.run.profiles=experimento-pesos
#    -> resultados/experimento-pesos/  (tabela.md, smaa.csv, vencedores-lp.csv, tau.csv, empates.csv, ...)

# 3. Sensibilidade ao percentil de aparo e à regra de imputação — Seção 5.3
mvn spring-boot:run -Dspring-boot.run.profiles=experimento-sensibilidade
#    -> resultados/experimento-sensibilidade/  (tabela.md, sensibilidade.csv,
#       vencedores-por-vetor.csv, vencedores-lp.csv, smaa.csv)
```

O controle sem piso de completude do passo 1 é uma segunda rodada com outra
saída:

```bash
mvn spring-boot:run -Dspring-boot.run.profiles=experimento \
  -Dspring-boot.run.arguments="--mercador.recomendacao.completude-minima=0.0 --mercador.experimento.saida=resultados/experimento-classe-10nov-sem-piso"
```

Use `-Dspring-boot.run.arguments="--chave=valor"` para sobrepor parâmetros, e
não `-Dchave=valor`: o `spring-boot:run` abre outra JVM e a propriedade do Maven
não chega à aplicação.

O que cada artefato mede:

- `vencedores-lp.csv`: para cada loja, o resultado de um programa linear que
  busca o vetor de pesos em que ela tem a maior vantagem sobre todas as demais
  (`VencedoresPotenciais`). A coluna `situacao` diz se ela vence com algum
  vetor (`VENCE`, margem positiva), só empata com a vencedora no melhor caso
  (`SO_EMPATA`) ou nunca vence. É o que confirma, sem sorteio, quais lojas o
  SMAA encontrou vencendo.
- `empates.csv`: quantas lojas empatam na nota em cada ranking. Sem empate, a
  fração de pares de lojas na mesma ordem é exatamente (1 + τb) / 2.
- `sensibilidade.csv`: para cada cenário (um parâmetro mudado, o outro no
  padrão), a primeira colocada, o τb e o top-6 contra o padrão, por braço.

As regras de imputação alternativas (`RegraDeImputacao`) existem só para o
experimento 3: a produção usa sempre a mediana.

---

## Coleta de dados

A base do artigo foi obtida por consultas manuais à interface pública do Preço
da Hora Bahia, transcritas para CSV e carregadas pelo `CsvSeedAdapter`.

O coletor automático (`PrecoDaHoraAdapter`) vem **desligado**
(`mercador.fonte.preco-da-hora.habilitado: false`) e deve permanecer assim até
haver autorização da SEFAZ-BA. Os termos de uso da plataforma proíbem
engenharia reversa, limitam o acesso a uso pessoal e não comercial e vedam
reproduzir qualquer porção do serviço, sem ressalva acadêmica.

Com o coletor desligado, o `FonteConfig` usa automaticamente o
`CsvSeedAdapter`, e ingestão, motor e experimentos rodam sobre a base
carregada.

O job de coleta (Spring Batch) já está implementado: grade de varredura, limite
de taxa, nova tentativa, descarte com contabilidade e retomada, com diário em
`execucao_coleta`. Com Salvador inteira, raio de 3 km e 10 termos, o plano tem
**72 pontos × 10 termos × 4 páginas = 2.880 consultas, cerca de 0,8 h** a 1
requisição por segundo.

---

## Distância por rota (não implementada)

A distância em linha reta subestima o deslocamento em Salvador, uma península
de relevo acidentado. A porta `DistanciaPort` existe para isso, mas hoje só tem
a implementação `HaversineDistancia`. O `docker-compose.yml` reserva um serviço
OSRM (perfil `routing`) e o `application.yml` reserva `mercador.osrm.*` e
`finalistas-para-rota`, mas **ainda não há adaptador OSRM**, e ligar
`mercador.osrm.habilitado` não muda nada. Calcular a rota só para os finalistas
é trabalho futuro.

---

## Estrutura

```
src/main/java/br/mercador/
├── api/                      controllers REST, DTOs e tratamento de erros
├── basket/domain/            lista de compras, itens e classes aceitas
├── catalog/                  produtos e classes (JPA + busca por trigrama)
├── merchant/persistence/     estabelecimentos (JPA + consulta espacial PostGIS)
├── pricing/persistence/      observações e projeções materializadas
├── ingestion/
│   ├── PriceSourcePort       a porta que isola a fonte
│   ├── adapter/              PrecoDaHora (desligado) e CsvSeed
│   ├── grid/                 grade de varredura
│   ├── batch/                job de coleta
│   ├── seed/                 cargas das bases manuais
│   └── persistence/          escrita em lote (upsert)
├── recommendation/
│   ├── domain/               o motor: pontuação, BWM, SMAA — domínio puro, sem Spring
│   ├── application/          montagem dos candidatos e serviço de recomendação
│   └── adapter/              distância (Haversine)
├── experiment/               os três experimentos do artigo
└── shared/                   utilitários (geo, CSV)
```

O banco é PostgreSQL 16 com PostGIS e pg_trgm, com views materializadas de
preço vigente, descrição canônica e mediana regional. As observações de preço
são gravadas sem alteração, e o esquema evolui por migrações versionadas.
