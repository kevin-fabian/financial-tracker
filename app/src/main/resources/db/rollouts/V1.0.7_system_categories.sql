INSERT INTO categories (id, name, icon, user_id, transaction_type, active, "system", created_at, updated_at)
VALUES
    -- Income categories
    ('a1b2c3d1-0000-0000-0000-000000000001', 'Salary', 'attach_money', NULL, 'INCOME', TRUE, TRUE, NOW(), NOW()),
    ('a1b2c3d1-0000-0000-0000-000000000002', 'Business', 'storefront', NULL, 'INCOME', TRUE, TRUE, NOW(), NOW()),
    ('a1b2c3d1-0000-0000-0000-000000000003', 'Side Hustle', 'trending_up', NULL, 'INCOME', TRUE, TRUE, NOW(), NOW()),
    ('a1b2c3d1-0000-0000-0000-000000000004', 'Transfer In', 'arrow_downward', NULL, 'INCOME', TRUE, TRUE, NOW(), NOW()),
    -- Expense categories
    ('a1b2c3d2-0000-0000-0000-000000000001', 'Utilities & Bills', 'bolt', NULL, 'EXPENSE', TRUE, TRUE, NOW(), NOW()),
    ('a1b2c3d2-0000-0000-0000-000000000002', 'Transportation', 'directions_car', NULL, 'EXPENSE', TRUE, TRUE, NOW(), NOW()),
    ('a1b2c3d2-0000-0000-0000-000000000003', 'Food & Groceries', 'restaurant', NULL, 'EXPENSE', TRUE, TRUE, NOW(), NOW()),
    ('a1b2c3d2-0000-0000-0000-000000000004', 'Debt & Loans', 'credit_card', NULL, 'EXPENSE', TRUE, TRUE, NOW(), NOW()),
    ('a1b2c3d2-0000-0000-0000-000000000005', 'Family & Kids', 'family_restroom', NULL, 'EXPENSE', TRUE, TRUE, NOW(), NOW()),
    ('a1b2c3d2-0000-0000-0000-000000000006', 'Housing & Rent', 'home', NULL, 'EXPENSE', TRUE, TRUE, NOW(), NOW()),
    ('a1b2c3d2-0000-0000-0000-000000000007', 'Shopping & Personal Care', 'shopping_bag', NULL, 'EXPENSE', TRUE, TRUE, NOW(), NOW()),
    ('a1b2c3d2-0000-0000-0000-000000000008', 'Education', 'school', NULL, 'EXPENSE', TRUE, TRUE, NOW(), NOW()),
    ('a1b2c3d2-0000-0000-0000-000000000009', 'Healthcare', 'medical_services', NULL, 'EXPENSE', TRUE, TRUE, NOW(), NOW()),
    ('a1b2c3d2-0000-0000-0000-000000000010', 'Hobbies & Lifestyle', 'sports_esports', NULL, 'EXPENSE', TRUE, TRUE, NOW(), NOW()),
    ('a1b2c3d2-0000-0000-0000-000000000011', 'Others', 'category', NULL, 'EXPENSE', TRUE, TRUE, NOW(), NOW()),
    ('a1b2c3d3-0000-0000-0000-000000000001', 'Transfer Out', 'arrow_upward', NULL, 'EXPENSE', TRUE, TRUE, NOW(), NOW());
