import { NextRequest, NextResponse } from "next/server";
import { dbPool } from "@/lib/db/pool";
import { getCurrentUser } from "@/lib/auth/session";
import { csrfFailure, requestOriginAllowed } from "@/lib/auth/security";

export type CompanyRole = "owner" | "admin" | "editor" | "viewer";
const writeRoles: CompanyRole[] = ["owner", "admin", "editor"];
const adminRoles: CompanyRole[] = ["owner", "admin"];

export async function companyContext(request: NextRequest, allowed: CompanyRole[] = ["owner", "admin", "editor", "viewer"]) {
  if (!dbPool) return { response: NextResponse.json({ error: "База данных не настроена." }, { status: 503 }) } as const;
  const user = await getCurrentUser();
  if (!user) return { response: NextResponse.json({ error: "Требуется вход." }, { status: 401 }) } as const;
  const result = await dbPool.query(
    `SELECT c.id::text, c.legal_name AS "legalName", c.display_name AS "displayName",
            c.tax_id AS "taxId", c.description, c.website_url AS "websiteUrl",
            c.public_email AS "publicEmail", c.public_phone AS "publicPhone",
            c.status, m.role
       FROM company_memberships m JOIN companies c ON c.id = m.company_id
      WHERE m.user_id = $1 AND m.status = 'active' AND c.status <> 'blocked'
      ORDER BY CASE m.role WHEN 'owner' THEN 0 WHEN 'admin' THEN 1 ELSE 2 END, c.created_at
      LIMIT 1`, [user.id],
  );
  const company = result.rows[0];
  if (!company) return { user, company: null } as const;
  if (!allowed.includes(company.role as CompanyRole))
    return { response: NextResponse.json({ error: "Недостаточно прав для этого действия." }, { status: 403 }) } as const;
  return { user, company } as const;
}

export function writeGuard(request: NextRequest) {
  if (!requestOriginAllowed(request)) return csrfFailure();
  if (!request.headers.get("content-type")?.toLowerCase().includes("application/json"))
    return NextResponse.json({ error: "Ожидается JSON." }, { status: 415 });
  return null;
}

export async function audit(companyId: string, userId: string, entityType: string, entityId: string | null, action: string, summary: Record<string, unknown> = {}) {
  if (!dbPool) throw new Error("Database unavailable");
  await dbPool.query(
    `INSERT INTO audit_events(actor_user_id, company_id, entity_type, entity_id, action, change_summary)
     VALUES ($1, $2, $3, $4, $5, $6::jsonb)`,
    [userId, companyId, entityType, entityId, action, JSON.stringify(summary)],
  );
}

export { writeRoles, adminRoles };
