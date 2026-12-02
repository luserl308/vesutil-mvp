import { NextRequest, NextResponse } from "next/server";
import { dbPool } from "@/lib/db/pool";
import { audit, companyContext, writeGuard, writeRoles } from "@/lib/company/api";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";
const priceTypes=["fixed","from","up_to","range","on_request"];
const statuses=["draft","published","paused","archived"];

export async function GET(request:NextRequest){
 try{
  const c=await companyContext(request);if("response" in c)return c.response;
  if(!c.company)return NextResponse.json({data:[]});
  const result=await dbPool!.query(
   `SELECT o.id::text,o.branch_id::text AS "branchId",o.kind,o.title,o.description,o.price_type AS "priceType",
    o.price_min AS "priceMin",o.price_max AS "priceMax",o.currency,o.price_unit AS "priceUnit",
    o.minimum_quantity AS "minimumQuantity",o.quantity_unit AS "quantityUnit",o.pickup_available AS "pickupAvailable",
    o.delivery_available AS "deliveryAvailable",o.conditions,o.status,o.valid_until AS "validUntil",
    (SELECT '/api/media/' || d.id::text FROM offer_documents d WHERE d.offer_id=o.id ORDER BY d.uploaded_at DESC LIMIT 1) AS "imageUrl",
    COALESCE(m.name,s.name) AS category
    FROM offers o JOIN branches b ON b.id=o.branch_id
    LEFT JOIN materials m ON m.id=o.material_id LEFT JOIN service_types s ON s.id=o.service_type_id
    WHERE b.company_id=$1 ORDER BY o.updated_at DESC`,[c.company.id]);
  return NextResponse.json({data:result.rows});
 }catch{return NextResponse.json({error:"Не удалось загрузить предложения."},{status:503});}
}

export async function POST(request:NextRequest){
 const invalid=writeGuard(request);if(invalid)return invalid;
 try{
  const c=await companyContext(request,writeRoles);if("response" in c)return c.response;
  if(!c.company)return NextResponse.json({error:"Сначала создайте компанию."},{status:404});
  const b=await request.json();
  const branchId=typeof b.branchId==="string"?b.branchId:"";
  const kind=b.kind==="service"?"service":b.kind==="material_acceptance"?"material_acceptance":"material_purchase";
  const title=typeof b.title==="string"?b.title.trim().slice(0,200):"";
  const description=typeof b.description==="string"?b.description.slice(0,4000):null;
  const priceType=priceTypes.includes(b.priceType)?b.priceType:"on_request";
  const priceMin=b.priceMin==null?null:Number(b.priceMin),priceMax=b.priceMax==null?null:Number(b.priceMax);
  const minQty=b.minimumQuantity==null?null:Number(b.minimumQuantity);
  if(!/^[0-9a-f-]{36}$/i.test(branchId)||!title)return NextResponse.json({error:"Выберите филиал и укажите название предложения."},{status:400});
  if([priceMin,priceMax,minQty].some(v=>v!==null&&(!Number.isFinite(v)||v<0))||(priceMin!==null&&priceMax!==null&&priceMin>priceMax))
   return NextResponse.json({error:"Проверьте цены и минимальный объём."},{status:400});
  const branch=await dbPool!.query("SELECT id FROM branches WHERE id=$1 AND company_id=$2",[branchId,c.company.id]);
  if(!branch.rowCount)return NextResponse.json({error:"Филиал не принадлежит вашей компании."},{status:403});
  let materialId=null,serviceId=null;
  if(kind==="service"){
   const slug=typeof b.serviceSlug==="string"?b.serviceSlug:"";
   const found=await dbPool!.query("SELECT id FROM service_types WHERE slug=$1 AND is_active=true",[slug]);
   if(!found.rowCount)return NextResponse.json({error:"Выберите существующий тип услуги."},{status:400});
   serviceId=found.rows[0].id;
  }else{
   const slug=typeof b.materialSlug==="string"?b.materialSlug:"";
   const found=await dbPool!.query("SELECT id FROM materials WHERE slug=$1 AND is_active=true",[slug]);
   if(!found.rowCount)return NextResponse.json({error:"Выберите существующий материал."},{status:400});
   materialId=found.rows[0].id;
  }
  const created=await dbPool!.query(
   `INSERT INTO offers(branch_id,kind,material_id,service_type_id,title,description,price_type,price_min,price_max,currency,price_unit,minimum_quantity,quantity_unit,pickup_available,delivery_available,conditions,status)
    VALUES($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11,$12,$13,$14,$15,$16::jsonb,'draft') RETURNING id::text`,
   [branchId,kind,materialId,serviceId,title,description,priceType,priceMin,priceMax,
    typeof b.currency==="string"&&/^[A-Z]{3}$/.test(b.currency)?b.currency:"RUB",
    typeof b.priceUnit==="string"?b.priceUnit.slice(0,40):null,minQty,
    typeof b.quantityUnit==="string"?b.quantityUnit.slice(0,40):null,b.pickupAvailable===true,b.deliveryAvailable===true,
    JSON.stringify(typeof b.conditions==="object"&&b.conditions&&!Array.isArray(b.conditions)?b.conditions:{})]);
  const id=created.rows[0].id;
  await dbPool!.query(
   `INSERT INTO offer_price_history(offer_id,price_type,price_min,price_max,currency,price_unit,version)
    VALUES($1,$2,$3,$4,$5,$6,1)`,[id,priceType,priceMin,priceMax,typeof b.currency==="string"&&/^[A-Z]{3}$/.test(b.currency)?b.currency:"RUB",typeof b.priceUnit==="string"?b.priceUnit.slice(0,40):null]);
  await audit(c.company.id,c.user.id,"offer",id,"offer.created",{title,kind});
  return NextResponse.json({success:true,id,status:"draft"},{status:201});
 }catch{return NextResponse.json({error:"Не удалось создать предложение. Проверьте филиал, материал и поля цены."},{status:503});}
}

export async function PATCH(request:NextRequest){
 const invalid=writeGuard(request);if(invalid)return invalid;
 try{
  const c=await companyContext(request,writeRoles);if("response" in c)return c.response;
  if(!c.company)return NextResponse.json({error:"Компания не найдена."},{status:404});
  const b=await request.json();const id=typeof b.offerId==="string"?b.offerId:"";
  if(!/^[0-9a-f-]{36}$/i.test(id))return NextResponse.json({error:"Некорректное предложение."},{status:400});
  const current=await dbPool!.query(
   `SELECT o.*, br.status AS branch_status, co.status AS company_status FROM offers o JOIN branches br ON br.id=o.branch_id JOIN companies co ON co.id=br.company_id WHERE o.id=$1 AND br.company_id=$2`,[id,c.company.id]);
  if(!current.rowCount)return NextResponse.json({error:"Предложение не найдено."},{status:404});
  const old=current.rows[0];
  const title=typeof b.title==="string"?b.title.trim().slice(0,200):old.title;
  const description=typeof b.description==="string"?b.description.slice(0,4000):old.description;
  const status=statuses.includes(b.status)?b.status:old.status;
  if (status === "published" && (old.company_status !== "active" || old.branch_status !== "active"))
   return NextResponse.json({error:"Для публикации сначала активируйте компанию и филиал."},{status:409});
  const priceType=priceTypes.includes(b.priceType)?b.priceType:old.price_type;
  const priceMin=b.priceMin===undefined?old.price_min:b.priceMin===null?null:Number(b.priceMin);
  const priceMax=b.priceMax===undefined?old.price_max:b.priceMax===null?null:Number(b.priceMax);
  if(!title||[priceMin,priceMax].some(v=>v!==null&&(!Number.isFinite(Number(v))||Number(v)<0))||(priceMin!==null&&priceMax!==null&&Number(priceMin)>Number(priceMax)))
   return NextResponse.json({error:"Проверьте название и диапазон цен."},{status:400});
  const priceChanged=priceType!==old.price_type||String(priceMin)!==String(old.price_min)||String(priceMax)!==String(old.price_max);
  const client=await dbPool!.connect();
  try{
   await client.query("BEGIN");
   await client.query(
    `UPDATE offers SET title=$2,description=$3,status=$4,price_type=$5,price_min=$6,price_max=$7,
     price_unit=$8,minimum_quantity=$9,quantity_unit=$10,pickup_available=$11,delivery_available=$12,
     updated_at=now(),published_at=CASE WHEN $4='published' AND published_at IS NULL THEN now() ELSE published_at END
     WHERE id=$1`,
    [id,title,description,status,priceType,priceMin,priceMax,
     typeof b.priceUnit==="string"?b.priceUnit.slice(0,40):old.price_unit,
     b.minimumQuantity===undefined?old.minimum_quantity:b.minimumQuantity===null?null:Number(b.minimumQuantity),
     typeof b.quantityUnit==="string"?b.quantityUnit.slice(0,40):old.quantity_unit,
     typeof b.pickupAvailable==="boolean"?b.pickupAvailable:old.pickup_available,
     typeof b.deliveryAvailable==="boolean"?b.deliveryAvailable:old.delivery_available]);
   if(priceChanged){
    await client.query("UPDATE offer_price_history SET effective_to=now() WHERE offer_id=$1 AND effective_to IS NULL",[id]);
    await client.query(
     `INSERT INTO offer_price_history(offer_id,price_type,price_min,price_max,currency,price_unit,version)
      VALUES($1,$2,$3,$4,$5,$6,(SELECT COALESCE(MAX(version),0)+1 FROM offer_price_history WHERE offer_id=$1))`,
     [id,priceType,priceMin,priceMax,old.currency,typeof b.priceUnit==="string"?b.priceUnit.slice(0,40):old.price_unit]);
   }
   await client.query("COMMIT");
  }catch(e){await client.query("ROLLBACK");throw e;}finally{client.release();}
  await audit(c.company.id,c.user.id,"offer",id,"offer.updated",{priceChanged,status});
  return NextResponse.json({success:true,status});
 }catch{return NextResponse.json({error:"Не удалось обновить предложение."},{status:503});}
}
