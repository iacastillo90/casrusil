# D12: aprobar la cotización crea un BORRADOR de factura (no emite). Se revisa sin emitir,
# para no consumir el folio 203 ni cambiar los esperados de la v6.
act SALES shots/18b-cotizacion-aprobada /crm/quotes '[{"role":["button","Aprobar"]},{"wait":2500},{"dump":true,"tag":"aprobada"}]'
act SALES shots/18c-borrador-desde-cotizacion /crm/quotes '[{"role":["link","Revisar y emitir"]},{"wait":3000},{"dump":true,"tag":"borrador"},{"shot":"paso1"},{"role":["button","Siguiente"]},{"role":["button","Siguiente"]},{"role":["button","Siguiente"]},{"wait":1000},{"dump":true,"tag":"revisar"}]'
echo "##### API borradores"; api SALES GET /invoices/drafts | cut -c1-1500
