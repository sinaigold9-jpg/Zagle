function isValidDatabase(db) {
  return Boolean(
    db &&
    typeof db.prepare === "function"
  );
}

function prepareStatement(db, sql, values) {
  if (!isValidDatabase(db)) {
    throw new Error("database_not_configured");
  }

  if (
    typeof sql !== "string" ||
    !sql.trim()
  ) {
    throw new Error("invalid_sql_statement");
  }

  if (!Array.isArray(values)) {
    throw new Error("invalid_sql_parameters");
  }

  const statement = db.prepare(sql);

  return values.length > 0
    ? statement.bind(...values)
    : statement;
}

export function getD1(env) {
  const db = env?.DB;

  if (!isValidDatabase(db)) {
    return null;
  }

  return db;
}

export async function checkD1(db) {
  if (!isValidDatabase(db)) {
    return false;
  }

  try {
    const result = await db
      .prepare("SELECT 1 AS ok")
      .first();

    return result?.ok === 1;
  } catch {
    return false;
  }
}

export async function d1Run(
  db,
  sql,
  values = []
) {
  const statement = prepareStatement(
    db,
    sql,
    values
  );

  return statement.run();
}

export async function d1First(
  db,
  sql,
  values = []
) {
  const statement = prepareStatement(
    db,
    sql,
    values
  );

  return statement.first();
}

export async function d1All(
  db,
  sql,
  values = []
) {
  const statement = prepareStatement(
    db,
    sql,
    values
  );

  const result = await statement.all();

  if (
    !result ||
    !Array.isArray(result.results)
  ) {
    throw new Error("invalid_database_result");
  }

  return result.results;
}
