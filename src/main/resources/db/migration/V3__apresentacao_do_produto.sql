-- ---------------------------------------------------------------
-- A apresentacao curada de cada GTIN, levada ao banco.
--
-- O problema: dentro de uma classe, dois GTINs da MESMA MARCA aparecem na tela
-- com nome identico. Betania tem dois codigos de leite UHT integral 1 L
-- ("com tampa" e sem), a Finna tem tres de farinha de trigo (papel, plastico e
-- vitaminada) e Sadia e Seara tem dois cada de coxa (IQF e bandeja). Na folha
-- de marcas isso vira duas ou tres linhas "Betania" indistinguiveis, e
-- desmarcar uma delas e escolher no escuro.
--
-- Por que nenhuma coluna existente resolve: `unidade_medida` e
-- `quantidade_embalagem` sao, por construcao, IGUAIS entre membros da mesma
-- classe — e o invariante da ADR-013 2.3 recusa a carga se nao forem. Ou seja,
-- as duas unicas colunas descritivas do produto classificado sao exatamente as
-- que o invariante obriga a serem identicas. `descricao_canonica` nasce da
-- nota e nao serve (Achado 11): o Finna `7896090590100` e vitaminado e a nota
-- o descreve como "TRADICIONAL".
--
-- O texto que distingue ja existia e era jogado fora. A coluna `apresentacao`
-- de `seed/produto-classe.csv` ("integral 1 L com tampa", "IQF zip 1 kg") era
-- lida pela carga somente para DERIVAR unidade e quantidade; o texto em si nao
-- era gravado em lugar nenhum. Esta coluna o guarda.
--
-- NULL e permitido, e e a maioria: produto nasce de observacao, e a esmagadora
-- maioria dos GTINs da base nunca entra em classe nenhuma. Apresentacao e
-- transcricao CURADA, confirmada fora da fonte (GS1 ou embalagem fisica) — nao
-- ha como inventa-la para quem nao passou pela curadoria, e inventar seria
-- justamente o risco que a 2.3 existe para barrar.
--
-- Sem UNIQUE aqui, de proposito. A regra "dentro de uma classe, (marca,
-- apresentacao) nao se repete" e verificada na carga, que falha ANTES de tocar
-- o banco e diz o arquivo, a linha e os dois GTINs em conflito. E o mesmo
-- caminho da 2.3: `CargaDeClasses` recusa com a lista na mensagem, porque
-- falhar na carga e melhor que descobrir na analise. Um indice unico so
-- trocaria essa mensagem por uma violacao de constraint no meio de um
-- batchUpdate.
-- ---------------------------------------------------------------

ALTER TABLE produto ADD COLUMN apresentacao TEXT;

COMMENT ON COLUMN produto.apresentacao IS
    'Transcricao curada da apresentacao do GTIN, de seed/produto-classe.csv. '
    'Distingue membros de mesma marca dentro de uma classe. Nulo para GTIN sem '
    'classe.';
