#!/bin/bash
# Reproduce la auditoría v7 en el mismo orden que la v6, con login real por el formulario.
# Uso: escenario.sh <dir de trabajo>  (con back en 8190 y front en 3190, base vacía)
set -u
S=$(cd "$(dirname "$0")" && pwd); D=$S/datos; W=$1; cd "$W"; mkdir -p shots dl; export DL_DIR=$W/dl
cp $S/*.mjs .; [ -e node_modules ] || ln -s /opt/node-tools/node_modules node_modules
act() { echo "##### $*" | cut -c1-200; node act.mjs seed.json "$@" 2>&1 | grep -E "API (POST|PUT|PATCH|DELETE)|TOAST|DUMP|MAIN|DIALOG|STEP ERROR|DOWNLOAD" | cut -c1-2500; }
api() { node api.mjs seed.json "$@"; }
node seed.mjs seed.json > seed.log
node mkcaf.mjs 76111111-6 33 201 210 caf33.xml; node mkcaf.mjs 76111111-6 39 1 10 caf39.xml
RECEPTOR='[{"fillSel":["#rutReceptor","78.777.777-5"]},{"fillSel":["#razonSocialReceptor","Cliente Tres SpA"]},{"role":["button","Siguiente"]},{"fill":["Descripción","Asesoría de implementación"]},{"fill":["Cantidad","1"]},{"fill":["Precio unitario","300000"]},{"role":["button","Siguiente"]},{"role":["button","Siguiente"]},{"role":["button","Emitir documento"]},{"wait":3000},{"dump":true}]'
act ACCOUNTANT shots/01-perfil-tributario /accounting/tax-profile '[{"select":["#tax-regime","REGIME_14D3_PROPYME_GENERAL"]},{"fillSel":["#tax-ppm","0,25"]},{"role":["button","Crear perfil"]},{"wait":1500}]'
act ACCOUNTANT shots/02-f22 /accounting/annual-close '[{"role":["button","Calcular F22"]},{"wait":2000}]'
act ACCOUNTANT shots/03-import-106 /invoices "[{\"role\":[\"button\",\"Importar CSV\"]},{\"role\":[\"button\",\"Ventas\"]},{\"upload\":[\"#csv-file\",\"$D/venta106.csv\"]},{\"role\":[\"button\",\"Importar\"]},{\"wait\":2500}]"
act ACCOUNTANT shots/04-honorarios /fees "[{\"role\":[\"button\",\"Importar Boletas\"]},{\"upload\":[\"#fee-file\",\"$D/honorarios.csv\"]},{\"role\":[\"button\",\"Importar\"]},{\"wait\":2500}]"
for p in f29 income balance ledger; do act ACCOUNTANT shots/05-$p /accounting/$p '[{"wait":1500}]'; done
act ADMIN shots/06-empresa /settings/company '[{"fill":["Dirección Comercial","Av. Providencia 1234"]},{"fill":["Email Contacto","contacto@andes.test"]},{"fill":["Teléfono","+56 2 2345 6789"]},{"fill":["Giro","Comercio al por mayor de artículos de oficina"]},{"fill":["Código de actividad","466909"]},{"fill":["Comuna","Providencia"]},{"role":["button","Guardar cambios"]},{"wait":2000}]'
for f in caf33 caf39; do act ADMIN shots/07-$f /sii/caf "[{\"upload\":[\"#caf-file\",\"$W/$f.xml\"]},{\"role\":[\"button\",\"Cargar CAF\"]},{\"wait\":2500}]"; done
act ACCOUNTANT shots/08-emite-201 /invoices/new "$RECEPTOR"
act SALES shots/09-emite-202 /invoices/new "$RECEPTOR"
act SALES shots/10-pos /pos '[{"fill":["Código de barras o SKU…","SKU-001"]},{"role":["button","Agregar"]},{"fill":["Código de barras o SKU…","SKU-001"]},{"role":["button","Agregar"]},{"role":["button","Efectivo"]},{"wait":1000}]'
act ADMIN shots/11-oc /procurement '[{"role":["button","Nueva orden"]},{"fillSel":["#supplier-rut","79.444.444-7"]},{"fillSel":["#supplier-name","Proveedor Sur SA"]},{"fillSel":["#delivery-date","2026-12-20"]},{"select":["#line-product","1"]},{"fillSel":["#line-quantity","50"]},{"fillSel":["#line-price","2800"]},{"role":["button","Crear orden"]},{"wait":1500},{"role":["button","Enviar"]},{"wait":1500},{"role":["button","Recibir"]},{"wait":2000}]'
act ACCOUNTANT shots/12-import-5004 /invoices "[{\"role\":[\"button\",\"Importar CSV\"]},{\"role\":[\"button\",\"Compras\"]},{\"upload\":[\"#csv-file\",\"$D/compra5004-oc.csv\"]},{\"role\":[\"button\",\"Importar\"]},{\"wait\":2500}]"
for e in "15.111.111-4|Pedro Rojas|600000" "16.222.222-8|Ana Soto|1200000"; do IFS='|' read r n s <<< "$e"
  act ADMIN shots/13-empleado-${n%% *} /payroll "[{\"role\":[\"button\",\"empleado\"]},{\"fillSel\":[\"#emp-rut\",\"$r\"]},{\"fillSel\":[\"#emp-nombre\",\"$n\"]},{\"fillSel\":[\"#emp-sueldo\",\"$s\"]},{\"select\":[\"#emp-contrato\",\"INDEFINIDO\"]},{\"select\":[\"#emp-afp\",\"Capital\"]},{\"select\":[\"#emp-salud\",\"FONASA\"]},{\"fillSel\":[\"#emp-ingreso\",\"2026-01-01\"]},{\"role\":[\"button\",\"Registrar empleado\"]},{\"wait\":2000}]"; done
USERID=$(MAX=50000 api ADMIN GET /company/users | grep -o '"id":"[^"]*","email":"user.a@[^"]*"' | cut -d'"' -f4)
api ADMIN PUT /payroll/employees/1/user "{\"userId\":\"$USERID\"}" | cut -c1-120
act ADMIN shots/14-nomina /payroll '[{"role":["button","Abrir período"]},{"wait":2000},{"role":["button","Calcular nómina"]},{"wait":3000}]'
act ACCOUNTANT shots/15-caja-egreso /treasury '[{"dump":true,"tag":"antes"},{"role":["button","Registrar Movimiento"]},{"clickSel":"#cash-type"},{"role":["option","Egreso"]},{"fillSel":["#cash-amount","8000"]},{"fillSel":["#cash-desc","Café y artículos de aseo"]},{"fillSel":["#cash-date","2026-12-10"]},{"role":["button","Guardar"]},{"wait":2500},{"dump":true,"tag":"despues-sin-recargar"}]'
api ADMIN POST /treasury/cash-entries '{"date":"2026-12-11","description":"Ingreso sin tipo (cliente antiguo)","amount":30000,"currency":"CLP"}' | cut -c1-120
act ADMIN shots/16-cartola /banking/reconciliation "[{\"role\":[\"button\",\"Importar cartola\"]},{\"upload\":[\"#statement-file\",\"$D/cartola.csv\"]},{\"fillSel\":[\"#statement-bank\",\"Banco de Chile\"]},{\"fillSel\":[\"#statement-account\",\"00-123-45678-9\"]},{\"clickSel\":\"[data-testid=statement-import] button[type=submit]\"},{\"wait\":2500}]"
act SALES shots/17-lead /crm/leads '[{"role":["button","Nuevo lead"]},{"fillSel":["#lead-contact","María Pérez"]},{"fillSel":["#lead-company","Cliente Tres SpA"]},{"fillSel":["#lead-email","maria@clientetres.test"]},{"fillSel":["#lead-phone","+56 9 1234 5678"]},{"role":["button","Crear lead"]},{"wait":1500}]'
act SALES shots/18-cotizacion /crm/quotes '[{"role":["button","Nueva cotización"]},{"fillSel":["#quote-client","Cliente Tres SpA"]},{"fillSel":["#quote-rut","78.777.777-5"]},{"fillSel":["#quote-expiration","2026-12-31"]},{"fillSel":["#quote-description","Resma carta"]},{"fillSel":["#quote-quantity","2"]},{"fillSel":["#quote-price","150000"]},{"role":["button","Crear cotización"]},{"wait":1500}]'
[ -f "$S/escenario-cotizacion.sh" ] && . "$S/escenario-cotizacion.sh"
pay() { act ACCOUNTANT shots/$1 /accounting/partners "[{\"role\":[\"button\",\"Ver facturas de $2\"]},{\"clickSel\":\"button[aria-label\$='factura $3']\"},{\"wait\":1000},{\"role\":[\"radio\",\"$4\"]},$5{\"fillSel\":[\"#pago-fecha\",\"2026-12-08\"]},{\"select\":[\"#pago-cuenta\",\"BANCO\"]},{\"dump\":true,\"tag\":\"modal\"},{\"clickSel\":\"[role=dialog] button[type=submit]\"},{\"wait\":2500},{\"dump\":true,\"tag\":\"resultado\"},{\"shot\":\"resultado\"}]"; }
pay 19-pago-parcial-101 "Cliente Uno Ltda" 101 "Pago parcial" '{"fillSel":["#pago-monto","500000"]},'
pay 20-pago-total-101 "Cliente Uno Ltda" 101 "Pago total" ""
pay 21-pago-parcial-5001 "Proveedor Sur SA" 5001 "Pago parcial" '{"fillSel":["#pago-monto","400000"]},'
pay 22-pago-total-5001 "Proveedor Sur SA" 5001 "Pago total" ""
act ACCOUNTANT shots/23-sobrepago-102 /accounting/partners '[{"role":["button","Ver facturas de Cliente Uno Ltda"]},{"clickSel":"button[aria-label$=\"factura 102\"]"},{"wait":1000},{"role":["radio","Pago parcial"]},{"fillSel":["#pago-monto","3000000"]},{"fillSel":["#pago-fecha","2026-12-08"]},{"wait":500},{"dump":true,"tag":"modal"},{"shot":"modal"}]'
ID102=$(MAX=200000 api ADMIN GET /invoices | grep -o '"id":"[^"]*","companyId":{"value":"[^"]*"},"type":"FACTURA_ELECTRONICA","folio":102,' | cut -d'"' -f4)
echo "##### API sobrepago 102"; api ACCOUNTANT POST /accounting/ledger/partners/payments "{\"invoiceId\":\"$ID102\",\"fecha\":\"2026-12-08\",\"monto\":3000000,\"cuenta\":\"BANCO\"}"
act ADMIN shots/24-conciliacion /banking/reconciliation '[{"role":["button","Sugerencias"]},{"wait":2000},{"dump":true,"tag":"sugerencias"},{"shot":"sugerencias"},{"role":["button","Conciliar con este asiento"]},{"wait":2000}]'
for p in /treasury /accounting/partners /accounting/f29 /accounting/income /accounting/balance /accounting/ledger /dashboard; do act ACCOUNTANT shots/25$(echo $p|tr / -) $p '[{"wait":1500}]'; done
act ACCOUNTANT shots/26-cierre-auditoria /accounting/close '[{"role":["button","Auditar período"]},{"wait":4000}]'
echo "##### API facturas (B33)"; MAX=200000 api ADMIN GET /invoices > invoices-final.json
echo "##### API escudo"; api ADMIN GET /financial-shield/health
echo "##### API metricas panel"; api ADMIN GET /dashboard/finance/metrics
