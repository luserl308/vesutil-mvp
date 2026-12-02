import { NextRequest, NextResponse } from "next/server";
import { dbPool } from "@/lib/db/pool";
import { getCurrentUser } from "@/lib/auth/session";
import { audit, companyContext, writeGuard, adminRoles } from "@/lib/company/api";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";

export async function GET() {
  try {
    const context = await companyContext(new NextRequest("http://localhost"));
    if ("response" in context) return context.response;
    if (!context.company) return NextResponse.json({ company: null, role: null, branches: [] });
    const branches = await dbPool!.query(
      `SELECT id::text, name, address, city, region, postal_code AS "postalCode",
              latitude, longitude, contact_phone AS "contactPhone", contact_email AS "contactEmail",
              accepts_visitors AS "acceptsVisitors", status
         FROM branches WHERE company_id = $1 ORDER BY created_at`, [context.company.id],
    );
    return NextResponse.json({ company: context.company, role: context.company.role, branches: branches.rows });
  } catch { return NextResponse.json({ error: "Не удалось загрузить компанию." }, { status: 503 }); }
}

export async function POST(request: NextRequest) {
  const invalid = writeGuard(request); if (invalid) return invalid;
  const user = await getCurrentUser();
  if (!user) return NextResponse.json({ error: "Требуется вход." }, { status: 401 });
  if (!dbPool) return NextResponse.json({ error: "База данных не настроена." }, { status: 503 });
  try {
    const body = await request.json();
    const legalName = typeof body.legalName === "string" ? body.legalName.trim().slice(0, 240) : "";
    const displayName = typeof body.displayName === "string" ? body.displayName.trim().slice(0, 160) : legalName;
    const taxId = typeof body.taxId === "string" ? body.taxId.replace(/\s/g, "") : null;
    if (!legalName || !displayName) return NextResponse.json({ error: "Укажите юридическое и отображаемое название." }, { status: 400 });
    if (taxId && !/^[0-9]{10}([0-9]{2})?$/.test(taxId)) return NextResponse.json({ error: "ИНН должен содержать 10 или 12 цифр." }, { status: 400 });
    const client = await dbPool.connect();
    try {
      await client.query("BEGIN");
      const created = await client.query(
        `INSERT INTO companies(legal_name, display_name, tax_id, description, website_url, public_email, public_phone)
         VALUES ($1,$2,$3,$4,$5,$6,$7) RETURNING id::text`,
        [legalName, displayName, taxId || null, typeof body.description === "string" ? body.description.slice(0,3000) : null,
         typeof body.websiteUrl === "string" ? body.websiteUrl.slice(0,500) : null,
         typeof body.publicEmail === "string" ? body.publicEmail.slice(0,254) : null,
         typeof body.publicPhone === "string" ? body.publicPhone.slice(0,40) : null],
      );
      const companyId = created.rows[0].id;
      await client.query("INSERT INTO company_memberships(company_id,user_id,role) VALUES ($1,$2,'owner')", [companyId,user.id]);
      await client.query(
        `INSERT INTO audit_events(actor_user_id,company_id,entity_type,entity_id,action,change_summary)
         VALUES ($1,$2,'company',$2,'company.created','{}'::jsonb)`, [user.id,companyId],
      );
      await client.query("COMMIT");
      return NextResponse.json({ success: true, companyId }, { status: 201 });
    } catch (e) { await client.query("ROLLBACK"); if ((e as {code?:string}).code === "23505") return NextResponse.json({ error: "Компания с таким ИНН уже зарегистрирована." }, { status: 409 }); throw e; }
    finally { client.release(); }
  } catch { return NextResponse.json({ error: "Не удалось создать компанию." }, { status: 503 }); }
}

export async function PATCH(request: NextRequest) {
  const invalid = writeGuard(request); if (invalid) return invalid;
  try {
    const context = await companyContext(request, adminRoles);
    if ("response" in context) return context.response;
    if (!context.company) return NextResponse.json({ error: "Сначала создайте компанию." }, { status: 404 });
    const body = await request.json();
    const legalName = typeof body.legalName === "string" ? body.legalName.trim().slice(0,240) : context.company.legalName;
    const displayName = typeof body.displayName === "string" ? body.displayName.trim().slice(0,160) : context.company.displayName;
    const taxId = typeof body.taxId === "string" ? body.taxId.replace(/\s/g,"") : context.company.taxId;
    const status = body.status === "active" || body.status === "paused" ? body.status : context.company.status;
    if (body.status !== undefined && !["active", "paused"].includes(body.status))
      return NextResponse.json({ error: "Допустимые статусы компании: active или paused." }, { status: 400 });
    if (!legalName || !displayName || (taxId && !/^[0-9]{10}([0-9]{2})?$/.test(taxId)))
      return NextResponse.json({ error: "Проверьте название и ИНН компании." }, { status: 400 });
    await dbPool!.query(
      `UPDATE companies SET legal_name=$2, display_name=$3, tax_id=$4, description=$5,
       website_url=$6, public_email=$7, public_phone=$8, status=$9, updated_at=now() WHERE id=$1`,
      [context.company.id, legalName, displayName, taxId || null,
       typeof body.description === "string" ? body.description.slice(0,3000) : context.company.description,
       typeof body.websiteUrl === "string" ? body.websiteUrl.slice(0,500) : context.company.websiteUrl,
       typeof body.publicEmail === "string" ? body.publicEmail.slice(0,254) : context.company.publicEmail,
       typeof body.publicPhone === "string" ? body.publicPhone.slice(0,40) : context.company.publicPhone, status],
    );
    await audit(context.company.id, context.user.id, "company", context.company.id, body.status ? "company.status_changed" : "company.updated", { status, fields: Object.keys(body).filter(k => ["legalName","displayName","taxId","description","websiteUrl","publicEmail","publicPhone","status"].includes(k)) });
    return NextResponse.json({ success: true });
  } catch { return NextResponse.json({ error: "Не удалось обновить компанию." }, { status: 503 }); }
}
