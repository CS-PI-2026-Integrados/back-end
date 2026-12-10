-- MySQL 8: executar antes de publicar a API com CPF por comarca.
-- Use um cliente que suporte DELIMITER. Selecione o banco da aplicacao antes.
-- O DDL faz commits implicitos; executar em janela sem escritas de apenados.
-- Preserva os dados. Aceita tanto a coluna legada value quanto cpf.
DELIMITER $$
CREATE PROCEDURE migrate_convicted_cpf_per_district()
BEGIN
    DECLARE done INT DEFAULT 0;
    DECLARE index_name_to_drop VARCHAR(64);
    DECLARE global_cpf_indexes CURSOR FOR
        SELECT index_name FROM information_schema.statistics
        WHERE table_schema = DATABASE() AND table_name = 'convicted' AND non_unique = 0
        GROUP BY index_name
        HAVING COUNT(*) = 1 AND MAX(column_name) = 'cpf';
    DECLARE CONTINUE HANDLER FOR NOT FOUND SET done = 1;

    IF NOT EXISTS (SELECT 1 FROM information_schema.columns
        WHERE table_schema = DATABASE() AND table_name = 'convicted' AND column_name = 'cpf') THEN
        ALTER TABLE convicted CHANGE COLUMN `value` cpf VARCHAR(11) NOT NULL;
    END IF;

    IF NOT EXISTS (SELECT 1 FROM information_schema.statistics
        WHERE table_schema = DATABASE() AND table_name = 'convicted'
            AND index_name = 'uk_convicted_district_cpf') THEN
        ALTER TABLE convicted ADD CONSTRAINT uk_convicted_district_cpf UNIQUE (district_id, cpf);
    END IF;

    OPEN global_cpf_indexes;
    drop_indexes: LOOP
        FETCH global_cpf_indexes INTO index_name_to_drop;
        IF done = 1 THEN LEAVE drop_indexes; END IF;
        SET @cpf_index_ddl = CONCAT('ALTER TABLE convicted DROP INDEX `',
            REPLACE(index_name_to_drop, '`', '``'), '`');
        PREPARE cpf_index_stmt FROM @cpf_index_ddl;
        EXECUTE cpf_index_stmt;
        DEALLOCATE PREPARE cpf_index_stmt;
    END LOOP;
    CLOSE global_cpf_indexes;
END$$
CALL migrate_convicted_cpf_per_district()$$
DROP PROCEDURE migrate_convicted_cpf_per_district$$
DELIMITER ;
