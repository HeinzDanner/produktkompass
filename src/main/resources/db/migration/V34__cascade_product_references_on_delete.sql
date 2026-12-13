-- References managed from the other side (users, user tags, other products,
-- editorial assessments) must not block deleting a product.

ALTER TABLE app_user_favorites DROP CONSTRAINT fk_app_user_favorites_product;
ALTER TABLE app_user_favorites
    ADD CONSTRAINT fk_app_user_favorites_product
        FOREIGN KEY (product_id) REFERENCES products (id) ON DELETE CASCADE;

ALTER TABLE user_tag_products DROP CONSTRAINT fk_user_tag_products_product;
ALTER TABLE user_tag_products
    ADD CONSTRAINT fk_user_tag_products_product
        FOREIGN KEY (product_id) REFERENCES products (id) ON DELETE CASCADE;

ALTER TABLE product_alternatives DROP CONSTRAINT fk_product_alternatives_product;
ALTER TABLE product_alternatives
    ADD CONSTRAINT fk_product_alternatives_product
        FOREIGN KEY (product_id) REFERENCES products (id) ON DELETE CASCADE;

ALTER TABLE product_alternatives DROP CONSTRAINT fk_product_alternatives_alternative_product;
ALTER TABLE product_alternatives
    ADD CONSTRAINT fk_product_alternatives_alternative_product
        FOREIGN KEY (alternative_product_id) REFERENCES products (id) ON DELETE CASCADE;

ALTER TABLE editorial_assessments DROP CONSTRAINT fk_editorial_assessment_product;
ALTER TABLE editorial_assessments
    ADD CONSTRAINT fk_editorial_assessment_product
        FOREIGN KEY (product_id) REFERENCES products (id) ON DELETE CASCADE;
