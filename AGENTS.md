# Alerta Posada – reglas para agentes de código

Encargo: **cambiar solo el aspecto visual** (colores, tipografía, maquetación, iconos, animaciones, escena 3D). La lógica no se toca.

## Qué se puede cambiar
- `index.html`: el bloque `<style>` y el HTML que generan las funciones `heroe`, `vEstado`, `vActuar`, `vPlan`, `vRegistro`, `vAjustes`, `tarjetaAlerta`, `contactosHTML`, `vBloqueo` y los diálogos (`dlg*`). Se pueden cambiar clases, textos de interfaz, estructura y estilos.
- `escena.js`: la escena 3D (three.js r170 en `vendor/`). Debe seguir exportando `iniciarEscena(lienzo)` con los métodos `setNivel(n)` y `setCompacto(bool)`.
- `fonts/`, `icon-*.png`, `manifest.webmanifest` (nombre, colores, iconos).

## Qué NO se puede cambiar
- Funciones de lógica de `index.html`: `descifrar`, `cargarConfigRemota`, `actualizarConfig`, `ghURL`, `ghHead`, `leer`, `sincronizar`, `guardar`, `vivo`, `quedan`, `evaluar`, `cuentaAtras`, `nativo`, `altaAlerta`, `accAlerta`, `guardaSitu`, `enviaMsg`, `desbloquear`, `render` (solo se puede tocar su parte visual) y las llamadas a `AlertaNative.*` (puente con la app Android: avisos, icono, compartir, batería).
- Identificadores usados por el código: `#main`, `#heroe`, `#lienzo`, `#nav`, `#indicador`, `#toast`, `#sync`, `#kP`, `#kE` y los de los formularios (`#fInd`, `#fTit`, `#fHec`, `#fFue`, `#fUrl`, `#fOfi`, `#fDesc`, `#segN`, `#sS`, `#sN`, `#mN`, `#mD`, `#mA`, `#mM`, `#mX`); el atributo `data-v` de los botones de `nav`; las variables globales `CFG`, `REG`, `USER`, `VISTA`, `MODAL`.
- `config.enc.json`, la estructura de `registro.json` y la carpeta `android/` (salvo que se pida cambiar el icono de Android).

## Requisitos
- Funciona sin conexión: **ningún recurso externo** (ni Google Fonts ni CDN). Todo lo nuevo se guarda en el repositorio y se añade a `SHELL` en `sw.js`.
- Móvil primero (390 × 844), contraste suficiente, foco visible y respeto a `prefers-reduced-motion`.
- El color del nivel llega como `body[data-nivel=verde|amarillo|ambar|rojo]` y la variable CSS `--nv`.
- Textos en español.

## Probar y publicar
- Local: `python -m http.server 8000` y abrir `http://localhost:8000` (pide la clave del grupo; lee el registro real).
- Antes de publicar, subir `VERSION` en `sw.js` (p. ej. `alerta-v4` → `alerta-v5`).
- Publicar: push a `main` (GitHub Pages). La APK carga esta web, no hace falta recompilarla.
