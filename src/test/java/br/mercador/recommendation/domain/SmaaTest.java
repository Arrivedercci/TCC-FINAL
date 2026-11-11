package br.mercador.recommendation.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Mora no pacote do DOMINIO, e nao em {@code br.mercador.recommendation} como
 * os outros testes, por um motivo concreto: {@code sortearNoSimplex} e
 * package-private, e a uniformidade do amostrador so se verifica amostrando
 * direto. A alternativa era tornar o metodo publico — abrir a API para um teste
 * e pior que por o teste no pacote certo.
 */
@DisplayName("SMAA")
class SmaaTest {

    /** Sem aparo e sem piso: as alternativas sao exatamente as informadas. */
    private static final WeightedScoring MOTOR = new WeightedScoring(1.0, 0.0);

    private static CandidatoMercado mercado(String cnpj, double custo,
                                            double distancia, double completude) {
        return CandidatoMercado.sintetico(cnpj, "Mercado " + cnpj, null,
                BigDecimal.valueOf(custo), distancia, completude);
    }

    @Test
    @DisplayName("a mesma semente dá o mesmo resultado")
    void determinismo() {
        List<CandidatoMercado> candidatos = List.of(
                mercado("A", 80, 0.5, 1.0),
                mercado("B", 70, 2.5, 0.9),
                mercado("C", 90, 0.2, 0.8));

        var um = new Smaa(42, 5_000).analisar(candidatos, MOTOR);
        var outro = new Smaa(42, 5_000).analisar(candidatos, MOTOR);

        // Sem isto o numero da monografia nao e reproduzivel — e o mesmo
        // motivo pelo qual o arquivo de bracos foi congelado em CSV.
        assertThat(um.porMercado()).usingRecursiveComparison()
                .isEqualTo(outro.porMercado());
    }

    @Test
    @DisplayName("a semente é de fato usada: sementes diferentes, sequências diferentes")
    void sementeEUsada() {
        Pesos deUma = Smaa.sortearNoSimplex(new Random(1));
        Pesos deOutra = Smaa.sortearNoSimplex(new Random(2));

        // Comparar o PRIMEIRO sorteio de cada semente, e nao o b1 de uma
        // rodada inteira. A versao anterior deste teste afirmava
        // `b1(semente 1) != b1(semente 2)` sobre 20 mil amostras — e isso e
        // FLAKY: o b1 e k/20000, e dois sorteios independentes caem no mesmo k
        // com probabilidade da ordem de 0,4%, ou seja, uma falha a cada ~250
        // execucoes, por motivo nenhum. Esta versao e deterministica e afirma
        // a mesma coisa.
        assertThat(deUma).isNotEqualTo(deOutra);
    }

    @Test
    @DisplayName("sementes diferentes convergem para o mesmo b1")
    void sementesDiferentesConvergem() {
        List<CandidatoMercado> candidatos = List.of(
                mercado("A", 80, 0.5, 1.0),
                mercado("B", 70, 2.5, 0.9));

        double umA = b1De(new Smaa(1, 20_000).analisar(candidatos, MOTOR), "A");
        double outroA = b1De(new Smaa(2, 20_000).analisar(candidatos, MOTOR), "A");

        // 20 mil amostras do mesmo espaco: o erro padrao de uma proporcao e
        // ~0,0035, logo a diferenca de duas e ~0,005. A folga de 0,02 e quatro
        // erros padrao — aperta-la mais reintroduziria a flakiness que o teste
        // acima acabou de tirar.
        assertThat(Math.abs(umA - outroA)).isLessThan(0.02);
    }

    @Test
    @DisplayName("os índices de aceitabilidade somam 1")
    void b1SomaUm() {
        List<CandidatoMercado> candidatos = List.of(
                mercado("A", 80, 0.5, 1.0),
                mercado("B", 70, 2.5, 0.9),
                mercado("C", 90, 0.2, 0.8),
                mercado("D", 85, 1.5, 0.7));

        var resultado = new Smaa(7, 10_000).analisar(candidatos, MOTOR);

        double soma = resultado.porMercado().stream()
                .mapToDouble(Smaa.Aceitabilidade::b1).sum();
        assertThat(soma).isCloseTo(1.0, org.assertj.core.data.Offset.offset(1e-9));
    }

    @Test
    @DisplayName("o mercado dominado em tudo nunca vence, e não ganha peso central")
    void dominadoNaoVence() {
        List<CandidatoMercado> candidatos = List.of(
                mercado("BOM", 70, 0.5, 1.0),
                // Pior em preco, pior em distancia e pior em completude: nao ha
                // vetor de pesos no simplex que o eleja.
                mercado("RUIM", 90, 2.5, 0.6));

        var resultado = new Smaa(13, 5_000).analisar(candidatos, MOTOR);
        var ruim = aceitabilidadeDe(resultado, "RUIM");

        assertThat(ruim.vitorias()).isZero();
        assertThat(ruim.b1()).isZero();
        // Nulo e nao (1/3,1/3,1/3): um mercado que nao vence em parte nenhuma
        // do simplex nao tem "peso tipico de quem o escolheria", e preencher
        // inventaria um respondente que nao existe.
        assertThat(ruim.pesoCentral()).isNull();
    }

    @Test
    @DisplayName("o peso central de quem vence por ser barato é alto em preço")
    void pesoCentralTemSentido() {
        List<CandidatoMercado> candidatos = List.of(
                // O barato e longe: so vence quando o preco pesa.
                mercado("BARATO", 60, 2.9, 0.9),
                // O perto e caro: so vence quando a distancia pesa.
                mercado("PERTO", 95, 0.1, 0.9));

        var resultado = new Smaa(99, 20_000).analisar(candidatos, MOTOR);
        var barato = aceitabilidadeDe(resultado, "BARATO");
        var perto = aceitabilidadeDe(resultado, "PERTO");

        // E a leitura que o SMAA oferece e que nenhum vetor unico oferece:
        // QUEM escolheria cada mercado.
        assertThat(barato.pesoCentral().preco())
                .isGreaterThan(perto.pesoCentral().preco());
        assertThat(perto.pesoCentral().distancia())
                .isGreaterThan(barato.pesoCentral().distancia());
    }

    @Test
    @DisplayName("a amostragem é uniforme no simplex: cada peso tem média 1/3")
    void amostragemUniforme() {
        Random sorteio = new Random(2026);
        double somaPreco = 0;
        double somaDistancia = 0;
        double somaCompletude = 0;
        int n = 200_000;
        for (int i = 0; i < n; i++) {
            Pesos p = Smaa.sortearNoSimplex(sorteio);
            somaPreco += p.preco();
            somaDistancia += p.distancia();
            somaCompletude += p.completude();
        }

        // Uma Dirichlet(1,1,1) tem media 1/3 em cada componente. O jeito
        // ingenuo — tres uniformes divididas pela soma — daria media 1/3
        // tambem, mas com VARIANCIA menor: ele concentra no centro e
        // subamostra os vertices, que e onde o ranking muda. A media sozinha
        // nao distingue os dois; a variancia abaixo distingue.
        var tol = org.assertj.core.data.Offset.offset(0.005);
        assertThat(somaPreco / n).isCloseTo(1.0 / 3, tol);
        assertThat(somaDistancia / n).isCloseTo(1.0 / 3, tol);
        assertThat(somaCompletude / n).isCloseTo(1.0 / 3, tol);
    }

    @Test
    @DisplayName("a variância bate com a Dirichlet(1,1,1), não com a normalização ingênua")
    void varianciaDeDirichlet() {
        Random sorteio = new Random(2026);
        int n = 200_000;
        double soma = 0;
        double somaQuadrados = 0;
        for (int i = 0; i < n; i++) {
            double w = Smaa.sortearNoSimplex(sorteio).preco();
            soma += w;
            somaQuadrados += w * w;
        }
        double media = soma / n;
        double variancia = somaQuadrados / n - media * media;

        // Dirichlet(1,1,1): Var = a(A-a) / (A^2 (A+1)) com a=1, A=3
        //                      = 1*2 / (9*4) = 1/18 ~= 0,0556.
        // Tres uniformes normalizadas dariam ~0,0417 — e e exatamente esse
        // erro que este teste existe para pegar, porque ele nao aparece na
        // media nem em nenhuma asserticao de soma.
        assertThat(variancia).isCloseTo(1.0 / 18, org.assertj.core.data.Offset.offset(0.002));
    }

    @Test
    @DisplayName("sem candidatos, recusa em vez de devolver resultado vazio")
    void semCandidatos() {
        assertThatThrownBy(() -> new Smaa(1, 10).analisar(List.of(), MOTOR))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("espaco de pesos");
    }

    @Test
    @DisplayName("quando o piso corta todos, recusa em vez de dividir por zero")
    void pisoCortaTodos() {
        List<CandidatoMercado> candidatos = List.of(mercado("A", 80, 0.5, 0.2));
        var motorComPiso = new WeightedScoring(1.0, 0.5);

        // O denominador do b1 sao as amostras que PRODUZIRAM ranking. Se
        // nenhuma produziu, dividir daria NaN em todos os mercados — e um CSV
        // de NaN parece resultado.
        assertThatThrownBy(() -> new Smaa(1, 100).analisar(candidatos, motorComPiso))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("piso de completude");
    }

    /**
     * O b1 de um mercado pelo CNPJ.
     *
     * <p>Lanca AssertionError e nao devolve zero quando o mercado nao esta no
     * resultado: zero e um valor legitimo de b1 — significa "nunca vence" — e
     * devolve-lo para um mercado AUSENTE faria o teste passar por engano.
     */
    private static double b1De(Smaa.ResultadoSmaa resultado, String cnpj) {
        return aceitabilidadeDe(resultado, cnpj).b1();
    }

    private static Smaa.Aceitabilidade aceitabilidadeDe(
            Smaa.ResultadoSmaa resultado, String cnpj) {
        return resultado.porMercado().stream()
                .filter(a -> a.cnpj().equals(cnpj))
                .findFirst()
                .orElseThrow(() -> new AssertionError(
                        "mercado ausente no resultado do SMAA: " + cnpj));
    }

    @Test
    @DisplayName("amostras não positivas são recusadas na construção")
    void amostrasInvalidas() {
        assertThatThrownBy(() -> new Smaa(1, 0))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
