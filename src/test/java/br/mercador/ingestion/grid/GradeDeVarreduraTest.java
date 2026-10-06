package br.mercador.ingestion.grid;

import br.mercador.shared.geo.Haversine;

import br.mercador.ingestion.grid.GradeDeVarredura.CaixaDelimitadora;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GradeDeVarreduraTest {

    @Test
    @DisplayName("todos os pontos gerados caem dentro da caixa")
    void pontos_dentro_da_caixa() {
        var caixa = new CaixaDelimitadora(-13.0, -38.5, -12.9, -38.4);
        List<PontoGeografico> pontos = GradeDeVarredura.gerar(caixa, 3.0);

        assertThat(pontos).isNotEmpty();
        assertThat(pontos).allSatisfy(p -> {
            assertThat(p.latitude()).isBetween(caixa.latMin(), caixa.latMax() + 0.01);
            assertThat(p.longitude()).isBetween(caixa.lonMin(), caixa.lonMax() + 0.01);
        });
    }

    @Test
    @DisplayName("A PROPRIEDADE QUE IMPORTA: nao sobra buraco de cobertura na malha")
    void cobertura_sem_buracos() {
        var caixa = new CaixaDelimitadora(-13.0, -38.5, -12.9, -38.4);
        double raioKm = 3.0;
        List<PontoGeografico> pontos = GradeDeVarredura.gerar(caixa, raioKm);

        // Amostra o interior da caixa e confere que cada amostra esta coberta
        // por pelo menos um ponto da grade. O caso critico e o centro do
        // quadrado da malha, o lugar mais distante de qualquer no.
        int amostras = 25;
        double passoLat = (caixa.latMax() - caixa.latMin()) / amostras;
        double passoLon = (caixa.lonMax() - caixa.lonMin()) / amostras;

        for (int i = 0; i <= amostras; i++) {
            for (int j = 0; j <= amostras; j++) {
                double lat = caixa.latMin() + i * passoLat;
                double lon = caixa.lonMin() + j * passoLon;

                double menorDistancia = pontos.stream()
                        .mapToDouble(p -> Haversine.distanciaKm(lat, lon, p.latitude(), p.longitude()))
                        .min()
                        .orElseThrow();

                assertThat(menorDistancia)
                        .as("ponto (%.4f, %.4f) descoberto", lat, lon)
                        .isLessThanOrEqualTo(raioKm);
            }
        }
    }

    @Test
    @DisplayName("raio maior gera menos pontos")
    void raio_maior_gera_menos_pontos() {
        var caixa = CaixaDelimitadora.salvador();

        assertThat(GradeDeVarredura.gerar(caixa, 5.0).size())
                .isLessThan(GradeDeVarredura.gerar(caixa, 2.0).size());
    }

    @Test
    @DisplayName("rejeita raio nao positivo")
    void rejeita_raio_invalido() {
        assertThatThrownBy(() -> GradeDeVarredura.gerar(CaixaDelimitadora.salvador(), 0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("rejeita caixa invertida")
    void rejeita_caixa_invertida() {
        assertThatThrownBy(() -> new CaixaDelimitadora(-12.0, -38.5, -13.0, -38.4))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("a grade de Salvador tem tamanho utilizavel com raio de 3 km")
    void grade_de_salvador() {
        List<PontoGeografico> pontos = GradeDeVarredura.gerar(CaixaDelimitadora.salvador(), 3.0);

        // Salvador tem ~32 km de norte a sul e ~28 km de leste a oeste; com
        // espacamento de 3,6 km espera-se algo na casa das dezenas.
        assertThat(pontos.size()).isBetween(40, 150);
    }
}
