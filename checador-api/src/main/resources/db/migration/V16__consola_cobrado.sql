-- =====================================================================
-- Checador · V16 cobrado por mes (tendencia del ingreso en la consola)
--   Suma de los pagos registrados en la consola, por mes, de todas las empresas.
--   empresa_pago tiene RLS por empresa: la suma la hace una función SECURITY DEFINER.
-- =====================================================================

CREATE OR REPLACE FUNCTION consola_cobrado_por_mes(p_meses integer)
    RETURNS TABLE (mes text, monto numeric, pagos bigint)
    LANGUAGE sql STABLE SECURITY DEFINER
    SET search_path = public, pg_temp
AS $$
    WITH meses AS (
        SELECT generate_series(
                   date_trunc('month', (now() AT TIME ZONE 'America/Mexico_City')::date)
                       - make_interval(months => GREATEST(1, LEAST(24, p_meses)) - 1),
                   date_trunc('month', (now() AT TIME ZONE 'America/Mexico_City')::date),
                   interval '1 month')::date AS m
    )
    SELECT to_char(meses.m, 'YYYY-MM'), coalesce(sum(p.monto), 0), count(p.*)
    FROM meses
    LEFT JOIN empresa_pago p ON date_trunc('month', p.fecha)::date = meses.m
    GROUP BY meses.m
    ORDER BY meses.m
$$;

REVOKE ALL ON FUNCTION consola_cobrado_por_mes(integer) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION consola_cobrado_por_mes(integer) TO ${app_role};
