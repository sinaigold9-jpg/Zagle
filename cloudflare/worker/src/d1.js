export function getD1(env) {
  const db = env?.DB;

  if (!db || typeof db.prepare !== "function") {
    return null;
  }

  return db;
}

export async function d1Run(db, sql, values = []) {
  const statement = db.prepare(sql);

  const boundStatement =
    values.length > 0
      ? statement.bind(...values)
      : statement;

  return boundStatement.run();
}

export async function d1First(db, sql, values = []) {
  const statement = db.prepare(sql);

  const boundStatement =
    values.length > 0
      ? statement.bind(...values)
      : statement;

  return boundStatement.first();
}

export async function d1All(db, sql, values = []) {
  const statement = db.prepare(sql);

  const boundStatement =
    values.length > 0
      ? statement.bind(...values)
      : statement;

  const result = await boundStatement.all();

  return result.results ?? [];
}
