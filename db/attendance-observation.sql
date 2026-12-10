-- MySQL: aplicar no banco existente antes de publicar a API atualizada.
ALTER TABLE attendance ADD COLUMN observation VARCHAR(1000) NULL;
