-- O estado do alerta refletia só a última rodada gerada (recomendações N:1 por rodada).
-- O estado passa a ser o de cada recomendação, por rodada.
ALTER TABLE alert DROP COLUMN state;
