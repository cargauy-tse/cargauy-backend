# Se incluye desde los .sh de perf/. Compatible con el bash 3.2 de macOS.

# Exporta las variables de un archivo .env sin ejecutarlo (los valores pueden
# tener $, & o espacios). Lo ya exportado en la terminal tiene prioridad.
cargar_entorno() {
    local archivo="$1" linea clave valor
    local patron='^[[:space:]]*(export[[:space:]]+)?([A-Za-z_][A-Za-z0-9_]*)[[:space:]]*=[[:space:]]*(.*)$'
    [ -f "$archivo" ] || return 0
    while IFS= read -r linea || [ -n "$linea" ]; do
        [[ "$linea" =~ $patron ]] || continue
        clave="${BASH_REMATCH[2]}"
        valor="${BASH_REMATCH[3]}"
        while [[ "$valor" =~ [[:space:]]$ ]]; do
            valor="${valor%?}"
        done
        case "$valor" in
            \"*\" | \'*\') valor="${valor:1:${#valor}-2}" ;;
        esac
        if [ -z "${!clave+x}" ]; then
            export "$clave=$valor"
        fi
    done < "$archivo"
}
