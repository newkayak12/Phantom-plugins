SELECT DISTINCT o.id, -o.amount * 2 + 1 AS score, CASE WHEN o.paid THEN 'y' ELSE 'n' END paid,
  CAST(o.total AS DECIMAL(10, 2)), o.created::date, count(*) OVER (PARTITION BY o.customer_id) n
FROM orders o
  JOIN (SELECT id FROM customers WHERE name LIKE 'A%' ESCAPE '!') c ON c.id = o.customer_id AND NOT o.deleted,
  generate_series(1, 3) g
WHERE o.status IN ('open', 'paid') AND o.amount BETWEEN 1 AND 10 AND o.note IS NOT NULL
  AND EXISTS (SELECT 1 FROM items i WHERE i.order_id = o.id) AND o.id NOT IN (SELECT order_id FROM refunds)
GROUP BY o.id
HAVING sum(o.amount) > 0
UNION ALL
(SELECT 1, 2, 3, 4, 5, 6 FROM dual)
ORDER BY 1 DESC
LIMIT 10 OFFSET 5;
