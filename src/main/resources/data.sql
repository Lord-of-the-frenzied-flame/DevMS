-- =====================================================================
-- Sample data. Every INSERT is guarded by NOT EXISTS, so running the
-- application many times never creates duplicates or overwrites data.
-- Disable completely with DB_INIT_MODE=never.
-- =====================================================================

-- Categories
INSERT INTO categories (name, description)
SELECT 'Wallets', 'Handmade leather wallets and card holders'
WHERE NOT EXISTS (SELECT 1 FROM categories WHERE name = 'Wallets');

INSERT INTO categories (name, description)
SELECT 'Belts', 'Full-grain leather belts'
WHERE NOT EXISTS (SELECT 1 FROM categories WHERE name = 'Belts');

INSERT INTO categories (name, description)
SELECT 'Bags', 'Leather handbags, totes and backpacks'
WHERE NOT EXISTS (SELECT 1 FROM categories WHERE name = 'Bags');

INSERT INTO categories (name, description)
SELECT 'Passport Covers', 'Leather passport covers and travel organisers'
WHERE NOT EXISTS (SELECT 1 FROM categories WHERE name = 'Passport Covers');

-- Products
INSERT INTO products (name, description, price, stock_quantity, version, category_id)
SELECT 'Classic Bifold Wallet', 'Slim bifold wallet in vegetable-tanned leather', 45.00, 30, 0, c.id
FROM categories c WHERE c.name = 'Wallets'
  AND NOT EXISTS (SELECT 1 FROM products WHERE name = 'Classic Bifold Wallet');

INSERT INTO products (name, description, price, stock_quantity, version, category_id)
SELECT 'Minimalist Card Holder', 'Holds up to 6 cards, hand-stitched edges', 25.00, 50, 0, c.id
FROM categories c WHERE c.name = 'Wallets'
  AND NOT EXISTS (SELECT 1 FROM products WHERE name = 'Minimalist Card Holder');

INSERT INTO products (name, description, price, stock_quantity, version, category_id)
SELECT 'Brown Dress Belt', '35 mm brown dress belt with brass buckle', 39.90, 20, 0, c.id
FROM categories c WHERE c.name = 'Belts'
  AND NOT EXISTS (SELECT 1 FROM products WHERE name = 'Brown Dress Belt');

INSERT INTO products (name, description, price, stock_quantity, version, category_id)
SELECT 'Black Casual Belt', '40 mm black casual belt', 35.00, 15, 0, c.id
FROM categories c WHERE c.name = 'Belts'
  AND NOT EXISTS (SELECT 1 FROM products WHERE name = 'Black Casual Belt');

INSERT INTO products (name, description, price, stock_quantity, version, category_id)
SELECT 'Leather Tote Bag', 'Large tote bag with inner zip pocket', 120.00, 8, 0, c.id
FROM categories c WHERE c.name = 'Bags'
  AND NOT EXISTS (SELECT 1 FROM products WHERE name = 'Leather Tote Bag');

INSERT INTO products (name, description, price, stock_quantity, version, category_id)
SELECT 'Crossbody Bag', 'Compact crossbody bag with adjustable strap', 89.50, 12, 0, c.id
FROM categories c WHERE c.name = 'Bags'
  AND NOT EXISTS (SELECT 1 FROM products WHERE name = 'Crossbody Bag');

INSERT INTO products (name, description, price, stock_quantity, version, category_id)
SELECT 'Travel Passport Cover', 'Passport cover with boarding-pass slot', 29.00, 40, 0, c.id
FROM categories c WHERE c.name = 'Passport Covers'
  AND NOT EXISTS (SELECT 1 FROM products WHERE name = 'Travel Passport Cover');

-- Customers
INSERT INTO customers (first_name, last_name, email, phone)
SELECT 'Nino', 'Beridze', 'nino.beridze@example.com', '+995555123456'
WHERE NOT EXISTS (SELECT 1 FROM customers WHERE email = 'nino.beridze@example.com');

INSERT INTO customers (first_name, last_name, email, phone)
SELECT 'Giorgi', 'Kapanadze', 'giorgi.kapanadze@example.com', '+995555654321'
WHERE NOT EXISTS (SELECT 1 FROM customers WHERE email = 'giorgi.kapanadze@example.com');

INSERT INTO customers (first_name, last_name, email, phone)
SELECT 'Anna', 'Smith', 'anna.smith@example.com', '+447700900123'
WHERE NOT EXISTS (SELECT 1 FROM customers WHERE email = 'anna.smith@example.com');

-- Favourite products (@ManyToMany join table)
INSERT INTO customer_favorite_products (customer_id, product_id)
SELECT c.id, p.id FROM customers c, products p
WHERE c.email = 'nino.beridze@example.com' AND p.name IN ('Classic Bifold Wallet', 'Leather Tote Bag')
  AND NOT EXISTS (SELECT 1 FROM customer_favorite_products f WHERE f.customer_id = c.id AND f.product_id = p.id);

INSERT INTO customer_favorite_products (customer_id, product_id)
SELECT c.id, p.id FROM customers c, products p
WHERE c.email = 'giorgi.kapanadze@example.com' AND p.name = 'Classic Bifold Wallet'
  AND NOT EXISTS (SELECT 1 FROM customer_favorite_products f WHERE f.customer_id = c.id AND f.product_id = p.id);
