package br.mercador.shared.geo;

import org.assertj.core.data.Offset;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class HaversineTest {

    @Test
    @DisplayName("distancia de um ponto a ele mesmo e zero")
    void mesmo_ponto() {
        assertThat(Haversine.distanciaKm(-12.97, -38.51, -12.97, -38.51)).isZero();
    }

    @Test
    @DisplayName("reproduz a distancia que a propria fonte informou")
    void confere_com_a_fonte() {
        // Da captura real: centro da busca em Salvador e o estabelecimento
        // PONTO DAS FESTAS, na Pituba. A fonte devolveu distancia = 6.8098 km.
        double calculada = Haversine.distanciaKm(
                -12.97111, -38.51083,
                -13.0070252, -38.4599218);

        assertThat(calculada).isCloseTo(6.8098, Offset.offset(0.05));
    }

    @Test
    @DisplayName("o caso Itaparica: 14 km em linha reta que na pratica sao um ferry")
    void vera_cruz_parece_perto() {
        // FRANGOS E CIA, em Vera Cruz, do outro lado da Baia de Todos os Santos.
        // A fonte devolveu 14.2062 km. O numero esta certo - e inutil como
        // criterio de decisao, que e exatamente o motivo do ADR-009.
        double calculada = Haversine.distanciaKm(
                -12.97111, -38.51083,
                -12.9997539, -38.6386046);

        assertThat(calculada).isCloseTo(14.2062, Offset.offset(0.1));
    }
}
