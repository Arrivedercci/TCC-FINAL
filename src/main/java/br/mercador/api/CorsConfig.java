package br.mercador.api;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * CORS para o cliente web.
 *
 * <p>O Flutter Web (e qualquer SPA) roda numa porta diferente da API, e o
 * navegador bloqueia a chamada sem estes cabecalhos. O servidor de
 * desenvolvimento do Flutter sorteia a porta a cada execucao, entao a lista
 * padrao usa curinga de porta em localhost.
 *
 * <p>Usa {@code allowedOriginPatterns} e nao {@code allowedOrigins}: o segundo
 * nao aceita curinga quando credenciais estao habilitadas, e falha no arranque.
 *
 * <p>O esquema faz parte da origem: {@code http://host} e {@code https://host}
 * sao origens DIFERENTES para o navegador. Por isso as duas do front publicado
 * ficam na lista -- liberar so uma troca um bloqueio por outro no dia da
 * migracao para TLS.
 *
 * <p>Em producao, troque por dominio explicito em {@code application.yml}:
 * <pre>
 * mercador:
 *   api:
 *     origens-permitidas: https://mercador.exemplo.br
 * </pre>
 */
@Configuration
public class CorsConfig implements WebMvcConfigurer {

    private final String[] origens;

    public CorsConfig(
            @Value("${mercador.api.origens-permitidas:https://mercador-front.app.ic.ufba.br,http://mercador-front.app.ic.ufba.br,http://localhost:[*],http://127.0.0.1:[*]}")
            String[] origens) {
        this.origens = origens;
    }

    @Override
    public void addCorsMappings(CorsRegistry registro) {
        registro.addMapping("/api/**")
                .allowedOriginPatterns(origens)
                .allowedMethods("GET", "POST", "OPTIONS")
                .allowedHeaders("*")
                .maxAge(3600);
    }
}
