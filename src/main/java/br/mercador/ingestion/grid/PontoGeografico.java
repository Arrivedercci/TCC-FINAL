package br.mercador.ingestion.grid;

/** Um ponto de consulta da varredura. */
public record PontoGeografico(double latitude, double longitude) {

    public PontoGeografico {
        if (latitude < -90 || latitude > 90) {
            throw new IllegalArgumentException("latitude fora de faixa: " + latitude);
        }
        if (longitude < -180 || longitude > 180) {
            throw new IllegalArgumentException("longitude fora de faixa: " + longitude);
        }
    }

    @Override
    public String toString() {
        return "%.5f,%.5f".formatted(latitude, longitude);
    }
}
