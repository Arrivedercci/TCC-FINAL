package br.mercador.recommendation.domain;


import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Carrega as matrizes de decisao medidas em 10/11/2026 como fixture.
 *
 * <p>Elas sao extratos do {@code ranking.csv} do experimento de classe, e os
 * pesos que a {@code pesos-metodologia.md} 3.1 reporta foram calculados delas
 * por uma implementacao INDEPENDENTE, em Python. E isso que as torna fixture
 * util: se o Java chegar nos mesmos numeros, duas implementacoes concordam — o
 * mesmo criterio que validou o experimento da ADR-013, que bateu em tres
 * caminhos (contagem manual, Python e Java).
 */
public final class MatrizDeFixture {

    public static final String CHEIA_ACIMA_DO_PISO =
            "/fixture/matriz-cheia-acima-do-piso-10nov.csv";
    public static final String CHEIA_UNIVERSO =
            "/fixture/matriz-cheia-universo-10nov.csv";
    public static final String SKU_ACIMA_DO_PISO =
            "/fixture/matriz-sku-acima-do-piso-10nov.csv";

    private MatrizDeFixture() {
    }

    public static MatrizDeDecisao carregar(String recurso) {
        return carregar(recurso, MatrizDeDecisao.SEM_APARO);
    }

    public static MatrizDeDecisao carregar(String recurso, double percentil) {
        List<double[]> linhas = lerLinhas(recurso);
        double[] custo = new double[linhas.size()];
        double[] distancia = new double[linhas.size()];
        double[] completude = new double[linhas.size()];
        for (int i = 0; i < linhas.size(); i++) {
            custo[i] = linhas.get(i)[0];
            distancia[i] = linhas.get(i)[1];
            completude[i] = linhas.get(i)[2];
        }
        return MatrizDeDecisao.dasColunas(custo, distancia, completude, percentil);
    }

    private static List<double[]> lerLinhas(String recurso) {
        try (InputStream entrada = MatrizDeFixture.class.getResourceAsStream(recurso)) {
            if (entrada == null) {
                throw new IllegalStateException("fixture ausente: " + recurso);
            }
            List<double[]> linhas = new ArrayList<>();
            try (BufferedReader leitor = new BufferedReader(
                    new InputStreamReader(entrada, StandardCharsets.UTF_8))) {
                String linha;
                while ((linha = leitor.readLine()) != null) {
                    if (linha.isBlank() || linha.startsWith("#")
                            || linha.startsWith("custo_cesta")) {
                        continue;
                    }
                    String[] campos = linha.split(",");
                    linhas.add(new double[]{
                            Double.parseDouble(campos[0]),
                            Double.parseDouble(campos[1]),
                            Double.parseDouble(campos[2])});
                }
            }
            return linhas;
        } catch (IOException e) {
            throw new UncheckedIOException("lendo fixture " + recurso, e);
        }
    }
}
