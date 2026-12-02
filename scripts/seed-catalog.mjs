import { Pool } from "pg";

const DATABASE_URL = process.env.DATABASE_URL;

const materials = [
  ["metal-scrap", "Черный металлолом", "ferrous-scrap", "Сталь и чугун: лом, обрезь и металлические изделия."],
  ["metal-scrap", "Цветной металлолом", "non-ferrous-scrap", "Алюминий, медь, латунь и другие цветные металлы."],
  ["plastic", "ПЭТ (PET)", "plastic-pet", "Полиэтилентерефталат: бутылки и другая ПЭТ-упаковка."],
  ["plastic", "ПНД (HDPE)", "plastic-hdpe", "Полиэтилен высокой плотности."],
  ["plastic", "Полипропилен (PP)", "plastic-pp", "Полипропиленовые изделия и отходы."],
  ["plastic", "ПВД (LDPE)", "plastic-ldpe", "Полиэтилен низкой плотности: плёнка и упаковка."],
  ["glass", "Стеклотара", "glass-container", "Стеклянные бутылки и банки."],
  ["paper-cardboard", "Гофрокартон", "paper-corrugated-cardboard", "Гофрированный упаковочный картон."],
  ["paper-cardboard", "Смешанная макулатура", "paper-mixed", "Бумага и картон разных сортов."],
  ["electronic-waste", "Электронное оборудование", "electronic-equipment", "Отслужившая электротехника и электронное оборудование."],
  ["construction-waste", "Бетон и железобетон", "construction-concrete", "Бетонный бой и железобетонные отходы."],
  ["construction-waste", "Кирпич и керамика", "construction-brick", "Бой кирпича и керамических материалов."],
];

const services = [
  ["waste-transport", "Вывоз отходов", "service-waste-removal", "Организация вывоза отходов с территории заказчика."],
  ["waste-transport", "Перевозка вторсырья", "service-recyclables-transport", "Перевозка вторичного сырья между площадками."],
  ["demolition", "Демонтаж зданий и сооружений", "service-building-demolition", "Демонтажные работы и разборка конструкций."],
  ["demolition", "Демонтаж внутри помещений", "service-interior-demolition", "Демонтаж перегородок, покрытий и инженерных элементов."],
  ["equipment-rental", "Аренда спецтехники", "service-equipment-rental", "Предоставление специальной техники в аренду."],
  ["equipment-rental", "Аренда контейнеров", "service-container-rental", "Предоставление контейнеров для сбора и вывоза отходов."],
  ["loading-unloading", "Погрузка и разгрузка", "service-loading-unloading", "Погрузочно-разгрузочные работы."],
];

function assertLocalDatabase() {
  if (!DATABASE_URL) throw new Error("DATABASE_URL is required.");
  const url = new URL(DATABASE_URL);
  const localHosts = new Set(["localhost", "127.0.0.1", "::1"]);
  if (!localHosts.has(url.hostname) || url.pathname.replace(/^\//, "") !== "vesutil") {
    throw new Error("Safety stop: catalog seed only runs against the local 'vesutil' database on localhost.");
  }
}

async function main() {
  assertLocalDatabase();
  const pool = new Pool({ connectionString: DATABASE_URL, max: 1 });
  const client = await pool.connect();
  try {
    await client.query("BEGIN");
    for (const [categorySlug, name, slug, description] of materials) {
      const result = await client.query(
        `INSERT INTO materials(category_id,name,slug,description,is_active)
         SELECT id,$2,$3,$4,true FROM catalog_categories
          WHERE slug=$1 AND kind='material'
         ON CONFLICT (slug) DO UPDATE SET category_id=EXCLUDED.category_id,
           name=EXCLUDED.name,description=EXCLUDED.description,is_active=true
         RETURNING id`,
        [categorySlug, name, slug, description],
      );
      if (!result.rowCount) throw new Error(`Material category not found: ${categorySlug}`);
    }
    for (const [categorySlug, name, slug, description] of services) {
      const result = await client.query(
        `INSERT INTO service_types(category_id,name,slug,description,is_active)
         SELECT id,$2,$3,$4,true FROM catalog_categories
          WHERE slug=$1 AND kind='service'
         ON CONFLICT (slug) DO UPDATE SET category_id=EXCLUDED.category_id,
           name=EXCLUDED.name,description=EXCLUDED.description,is_active=true
         RETURNING id`,
        [categorySlug, name, slug, description],
      );
      if (!result.rowCount) throw new Error(`Service category not found: ${categorySlug}`);
    }
    await client.query("COMMIT");
    console.log(`Local reference catalog ready: ${materials.length} materials, ${services.length} services.`);
    console.log("No companies, branches, offers, contacts, or prices were created.");
  } catch (error) {
    await client.query("ROLLBACK");
    throw error;
  } finally {
    client.release();
    await pool.end();
  }
}

main().catch((error) => {
  console.error(error instanceof Error ? error.message : error);
  process.exitCode = 1;
});
