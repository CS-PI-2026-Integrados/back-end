-- MySQL 8. Selecionar o banco da aplicacao; executar antes da publicacao,
-- em janela sem escritas de apenados. DDL tem commits implicitos.
-- Preserva a coluna legada value e todos os seus dados.
-- Nao usar para recuperar bancos afetados pela tentativa de renomear value.
DELIMITER $$
CREATE PROCEDURE migrate_convicted_cpf_tenant_isolation()
BEGIN
    DECLARE finished INT DEFAULT 0;
    DECLARE index_to_drop VARCHAR(64);
    DECLARE legacy_indexes CURSOR FOR
        SELECT index_name FROM information_schema.statistics
        WHERE table_schema = DATABASE() AND table_name = 'convicted' AND non_unique = 0
        GROUP BY index_name
        HAVING COUNT(*) = 1 AND MAX(column_name) = 'value';
    DECLARE CONTINUE HANDLER FOR NOT FOUND SET finished = 1;

    IF NOT EXISTS (SELECT 1 FROM information_schema.columns
        WHERE table_schema = DATABASE() AND table_name = 'convicted' AND column_name = 'value')
        OR EXISTS (SELECT 1 FROM information_schema.columns
        WHERE table_schema = DATABASE() AND table_name = 'convicted' AND column_name = 'cpf') THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Estrutura inesperada: conferir colunas value/cpf antes de migrar';
    END IF;

    IF EXISTS (SELECT 1 FROM convicted WHERE district_id IS NULL OR `value` IS NULL
        OR `value` NOT REGEXP '^[0-9]{11}$') THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Comarca ou CPF invalido: conferir dados antes de migrar';
    END IF;

    IF EXISTS (SELECT 1 FROM convicted GROUP BY district_id, `value` HAVING COUNT(*) > 1) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'CPFs duplicados na mesma comarca: conferir dados antes de migrar';
    END IF;

    IF NOT EXISTS (SELECT 1 FROM information_schema.statistics
        WHERE table_schema = DATABASE() AND table_name = 'convicted'
            AND index_name = 'uk_convicted_district_cpf_value') THEN
        ALTER TABLE convicted ADD CONSTRAINT uk_convicted_district_cpf_value UNIQUE (district_id, `value`);
    END IF;

    -- A protecao composta deve existir antes de remover a restricao global.
    OPEN legacy_indexes;
    drop_indexes: LOOP
        FETCH legacy_indexes INTO index_to_drop;
        IF finished = 1 THEN LEAVE drop_indexes; END IF;
        SET @cpf_tenant_ddl = CONCAT('ALTER TABLE convicted DROP INDEX `',
            REPLACE(index_to_drop, '`', '``'), '`');
        PREPARE cpf_tenant_stmt FROM @cpf_tenant_ddl;
        EXECUTE cpf_tenant_stmt;
        DEALLOCATE PREPARE cpf_tenant_stmt;
    END LOOP;
    CLOSE legacy_indexes;
END$$
CALL migrate_convicted_cpf_tenant_isolation()$$
DROP PROCEDURE migrate_convicted_cpf_tenant_isolation$$
DELIMITER ;
