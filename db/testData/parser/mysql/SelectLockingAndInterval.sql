SELECT * FROM jobs j WHERE j.run_at < now() - INTERVAL 5 minute ORDER BY j.id LIMIT 1 FOR UPDATE NOWAIT;
