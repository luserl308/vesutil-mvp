import { NextRequest, NextResponse } from "next/server";
import { dbPool } from "@/lib/db/pool";
import { audit, companyContext, writeGuard, writeRoles } from "@/lib/company/api";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";

export async function GET(request: NextRequest) {
  try {
    const context = await companyContext(request);
    if ("response" in context) return context.response;
    if (!context.company) return NextResponse.json({ data: [] });
    const result = await dbPool!.query(
      `SELECT id::text,name,address,city,region,postal_code AS "postalCode",latitude,longitude,
       contact_phone AS "contactPhone",contact_email AS "contactEmail",
       accepts_visitors AS "acceptsVisitors",status FROM branches WHERE company_id=$1 ORDER BY created_at`,
      [context.company.id]);
    return NextResponse.json({ data: result.rows });
  } catch { return NextResponse.json({ error: "Не удалось загрузить филиалы." }, { status: 503 }); }
}

export async function POST(request: NextRequest) {
  const invalid=writeGuard(request); if(invalid)return invalid;
  try {
    const context=await companyContext(request,writeRoles);
    if("response" in context)return context.response;
    if(!context.company)return NextResponse.json({error:"Сначала создайте компанию."},{status:404});
    const b=await request.json();
    const name=typeof b.name==="string"?b.name.trim().slice(0,160):"";
    const address=typeof b.address==="string"?b.address.trim().slice(0,500):"";
    const city=typeof b.city==="string"?b.city.trim().slice(0,120):"";
    const region=typeof b.region==="string"?b.region.trim().slice(0,120):"";
    if(!name||!address||!city)return NextResponse.json({error:"Название, адрес и город обязательны."},{status:400});
    const lat=b.latitude==null?null:Number(b.latitude), lon=b.longitude==null?null:Number(b.longitude);
    if((lat!==null&&(!Number.isFinite(lat)||lat < -90||lat>90))||(lon!==null&&(!Number.isFinite(lon)||lon < -180||lon>180)))
      return NextResponse.json({error:"Некорректные координаты."},{status:400});
    const result=await dbPool!.query(
      `INSERT INTO branches(company_id,name,address,city,region,postal_code,latitude,longitude,contact_phone,contact_email,accepts_visitors)
       VALUES($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11) RETURNING id::text`,
      [context.company.id,name,address,city,region||"Московская область",typeof b.postalCode==="string"?b.postalCode.slice(0,20):null,lat,lon,
       typeof b.contactPhone==="string"?b.contactPhone.slice(0,40):null,typeof b.contactEmail==="string"?b.contactEmail.slice(0,254):null,b.acceptsVisitors!==false]);
    const id=result.rows[0].id;
    await audit(context.company.id,context.user.id,"branch",id,"branch.created",{name,city});
    return NextResponse.json({success:true,id},{status:201});
  } catch { return NextResponse.json({error:"Не удалось создать филиал."},{status:503}); }
}

export async function PATCH(request: NextRequest) {
  const invalid=writeGuard(request); if(invalid)return invalid;
  try {
    const context=await companyContext(request,writeRoles);
    if("response" in context)return context.response;
    if(!context.company)return NextResponse.json({error:"Компания не найдена."},{status:404});
    const b=await request.json(); const id=typeof b.branchId==="string"?b.branchId:"";
    if(!/^[0-9a-f-]{36}$/i.test(id))return NextResponse.json({error:"Некорректный филиал."},{status:400});
    if (b.status !== undefined && !["draft","active","paused"].includes(b.status))
      return NextResponse.json({error:"Недопустимый статус филиала."},{status:400});
    if (b.status !== undefined && !["owner","admin"].includes(context.company.role))
      return NextResponse.json({error:"Менять статус филиала может владелец или администратор."},{status:403});
    if (b.status === "active" && context.company.status !== "active")
      return NextResponse.json({error:"Сначала опубликуйте компанию."},{status:409});
    const result=await dbPool!.query(
      `UPDATE branches SET name=COALESCE($3,name),address=COALESCE($4,address),city=COALESCE($5,city),
       region=COALESCE($6,region),contact_phone=COALESCE($7,contact_phone),contact_email=COALESCE($8,contact_email),
       accepts_visitors=COALESCE($9,accepts_visitors),status=COALESCE($10,status),updated_at=now()
       WHERE id=$1 AND company_id=$2 RETURNING id::text`,
      [id,context.company.id,typeof b.name==="string"?b.name.trim().slice(0,160):null,
       typeof b.address==="string"?b.address.trim().slice(0,500):null,typeof b.city==="string"?b.city.trim().slice(0,120):null,
       typeof b.region==="string"?b.region.trim().slice(0,120):null,typeof b.contactPhone==="string"?b.contactPhone.slice(0,40):null,
       typeof b.contactEmail==="string"?b.contactEmail.slice(0,254):null,typeof b.acceptsVisitors==="boolean"?b.acceptsVisitors:null,
       ["draft","active","paused","blocked"].includes(b.status)?b.status:null]);
    if(!result.rowCount)return NextResponse.json({error:"Филиал не найден."},{status:404});
    await audit(context.company.id,context.user.id,"branch",id,"branch.updated",{fields:Object.keys(b)});
    return NextResponse.json({success:true});
  } catch { return NextResponse.json({error:"Не удалось обновить филиал."},{status:503}); }
}
