# Seguridad y privacidad

## Activos sensibles

- MRZ usada para derivar BAC.
- Datos biográficos de DG1/DG11/DG12/DG13.
- Imagen facial de DG2.
- Número de documento y RUN.
- Resultado del control de acceso.

## Controles presentes

- Consentimiento explícito antes de aceptar tags NFC.
- Sin permiso de red.
- Sin almacenamiento de lecturas o fotografías.
- Backup y transferencia de datos desactivados.
- Capturas de pantalla bloqueadas.
- Token HMAC con clave Android Keystore no exportable.
- Comparación de hashes LDS con EF.SOD.
- Verificación de la firma de EF.SOD con el DSC incluido.
- Errores de usuario sin volcado de datos del documento.

## Riesgos pendientes

1. **Certificado no confiable:** un atacante podría presentar un chip con su
   propio DSC si no se valida contra CSCA Chile.
2. **Clonación/repetición:** lectura y autenticación pasiva no prueban por sí
   solas que el chip no fue clonado.
3. **Suplantación del titular:** la foto DG2 puede ser válida y la persona que
   presenta la tarjeta no ser su titular.
4. **OCR erróneo:** BAC fallará si la MRZ fue reconocida incorrectamente; los
   dígitos de control reducen, pero no eliminan, este riesgo.
5. **Decodificación de imagen:** JPEG2000 usa una biblioteca nativa; en
   producción conviene aislarla o reemplazarla por un decodificador
   sandboxed, y decodificar sólo después de verificar el hash.
6. **Dispositivo comprometido:** root, hooking o una app maliciosa con
   accesibilidad pueden alterar el flujo o capturar la pantalla.
7. **Finalidad excesiva:** leer todos los datos porque están disponibles no
   significa que sean necesarios para registrar una visita.

## Requisitos de producción

- Trust store CSCA oficial con firma, versionado y rotación.
- Validación PKIX/ICAO del DSC y política de algoritmos.
- Active Authentication o Chip Authentication verificadas cuando se anuncien.
- No leer DG3/DG4 sin necesidad, autorización legal y credenciales EAC.
- Backend con TLS, autenticación del dispositivo y prevención de replay.
- Cifrado en reposo, RBAC, logs de auditoría y retención automática.
- Evaluación de impacto, aviso de privacidad y procedimiento de derechos del
  titular.
- Pruebas con documentos de muestra; nunca subir MRZ, DG2, volcados NFC o
  certificados personales a issues públicos.
