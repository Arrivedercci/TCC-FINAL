package br.mercador.ingestion.grid;

import java.util.ArrayList;
import java.util.List;

/**
 * Gera os pontos de consulta que cobrem uma regiao.
 *
 * <p>A fonte responde por {@code termo + ponto + raio}, com teto de ~100
 * registros por consulta. Cobrir uma cidade exige varrer varios pontos, e o
 * espacamento precisa ser MENOR que o diametro do raio para nao deixar buracos
 * entre as circunferencias.
 *
 * <p>Raio pequeno tambem ataca o teto de paginacao: quanto menor a area, menor
 * a chance de a consulta estourar os 100 registros e devolver so os mais
 * baratos - que e o vies de amostragem descrito no ADR-010.
 */
public final class GradeDeVarredura {

    /** Comprimento de um grau de latitude, em km. Praticamente constante. */
    private static final double KM_POR_GRAU_LATITUDE = 111.32;

    /**
     * Fracao do raio usada como espacamento da malha.
     *
     * <p>Numa malha quadrada de passo S com circulos de raio R centrados nos
     * nos, o ponto pior coberto e o centro do quadrado, a S*sqrt(2)/2 do no mais
     * proximo. Cobertura total exige S <= R*sqrt(2) ~ 1,414*R. Acima disso
     * sobram buracos nos vaos da malha. 1,2 fica com folga abaixo do limite.
     */
    private static final double FATOR_ESPACAMENTO = 1.2;

    private GradeDeVarredura() {
    }

    /**
     * Pontos que cobrem o retangulo delimitado, com raio de consulta informado.
     *
     * @param raioKm raio de cada consulta; define o espacamento da malha
     */
    public static List<PontoGeografico> gerar(CaixaDelimitadora caixa, double raioKm) {
        if (raioKm <= 0) {
            throw new IllegalArgumentException("raioKm deve ser positivo: " + raioKm);
        }

        double espacamentoKm = raioKm * FATOR_ESPACAMENTO;
        double passoLatitude = espacamentoKm / KM_POR_GRAU_LATITUDE;

        List<PontoGeografico> pontos = new ArrayList<>();

        for (double lat = caixa.latMin(); lat <= caixa.latMax() + 1e-9; lat += passoLatitude) {
            // Um grau de longitude encurta conforme se afasta do equador, entao
            // o passo horizontal e recalculado a cada faixa de latitude. Usar
            // passo fixo adensaria a malha perto dos polos e a rarefaria no
            // equador - em Salvador o erro seria de ~2,6%, mas o codigo serve
            // para qualquer regiao.
            double kmPorGrauLongitude = KM_POR_GRAU_LATITUDE * Math.cos(Math.toRadians(lat));
            double passoLongitude = espacamentoKm / kmPorGrauLongitude;

            for (double lon = caixa.lonMin(); lon <= caixa.lonMax() + 1e-9; lon += passoLongitude) {
                pontos.add(new PontoGeografico(lat, lon));
            }
        }
        return List.copyOf(pontos);
    }

    /** Retangulo geografico. */
    public record CaixaDelimitadora(double latMin, double lonMin, double latMax, double lonMax) {

        public CaixaDelimitadora {
            if (latMin > latMax) {
                throw new IllegalArgumentException("latMin > latMax");
            }
            if (lonMin > lonMax) {
                throw new IllegalArgumentException("lonMin > lonMax");
            }
        }

        /** Envolve o municipio de Salvador. */
        public static CaixaDelimitadora salvador() {
            return new CaixaDelimitadora(-13.02, -38.55, -12.73, -38.29);
        }
    }
}
