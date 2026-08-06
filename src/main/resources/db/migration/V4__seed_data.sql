-- Seed: khong ghi id tuong minh — de identity tu sinh va sequence nhich theo,
-- FK tham chieu bang subselect theo name (name la unique trong seed nay).

INSERT INTO public.categories (name) VALUES
    ('Electronics'),
    ('Fashion');

INSERT INTO public.products (name, price, stock, version, category_id) VALUES
    ('iPhone 15 128GB',    22990000.00, 100, 0, (SELECT id FROM public.categories WHERE name = 'Electronics')),
    ('Samsung Galaxy S24', 19990000.00,  80, 0, (SELECT id FROM public.categories WHERE name = 'Electronics')),
    ('AirPods Pro 2',       5990000.00, 150, 0, (SELECT id FROM public.categories WHERE name = 'Electronics')),
    ('Nike Air Force 1',    2890000.00, 200, 0, (SELECT id FROM public.categories WHERE name = 'Fashion')),
    ('Levi''s 501 Jeans',   1590000.00, 120, 0, (SELECT id FROM public.categories WHERE name = 'Fashion'));

INSERT INTO public.flash_sales (product_id, sale_price, available_stock, start_at, end_at, status) VALUES
    ((SELECT id FROM public.products WHERE name = 'iPhone 15 128GB'),
     17990000.00,
     10,
     now() - interval '1 hour',
     now() + interval '7 days',
     'ACTIVE');
