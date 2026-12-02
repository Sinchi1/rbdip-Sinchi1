UPDATE customers
SET first_name = CASE
        WHEN strpos(full_name, ' ') > 1 AND strpos(full_name, ' ') < length(full_name)
            THEN split_part(full_name, ' ', 1)
        ELSE full_name
    END,
    last_name = CASE
        WHEN strpos(full_name, ' ') > 1 AND strpos(full_name, ' ') < length(full_name)
            THEN substring(full_name FROM strpos(full_name, ' ') + 1)
        ELSE ''
    END;

ALTER TABLE customers
    ALTER COLUMN first_name SET NOT NULL,
    ALTER COLUMN last_name SET NOT NULL,
    ADD CONSTRAINT customers_split_name_contact_key
        UNIQUE NULLS NOT DISTINCT (first_name, last_name, address, phone);
