import { NextRequest, NextResponse } from "next/server";
import { dbPool } from "@/lib/db/pool";
import { companyContext } from "@/lib/company/api";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";

export async function GET(request: NextRequest) {
  try {
    const context = await companyContext(request);
    if ("response" in context) return context.response;
    if (!context.company) return NextResponse.json({ materials: [], services: [] });
    const [materials, services] = await Promise.all([
      dbPool!.query(`SELECT slug,name FROM materials WHERE is_active=true ORDER BY name`),
      dbPool!.query(`SELECT slug,name FROM service_types WHERE is_active=true ORDER BY name`),
    ]);
    return NextResponse.json({ materials: materials.rows, services: services.rows });
  } catch {
    return NextResponse.json({ error: "Не удалось загрузить справочник." }, { status: 503 });
  }
}
