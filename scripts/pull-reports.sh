#!/usr/bin/env sh
set -eu

device="${1:-${ADB_DEVICE:-}}"
out_dir="${OUT_DIR:-reports}"
app_id="${APP_ID:-dev.wmjump}"
timestamp="$(date +%Y%m%d-%H%M%S)"

if [ -z "$device" ]; then
  echo "Usage: $0 <phone-ip:adb-port>" >&2
  echo "Example: $0 192.168.1.141:45239" >&2
  exit 2
fi

mkdir -p "$out_dir"
adb connect "$device" >/dev/null

validate_csv() {
  file="$1"
  header="$(sed -n '1p' "$file")"

  case "$header" in
    elapsed_ms,recorded_at,activity,acc_x_g,acc_y_g,acc_z_g,acc_magnitude_g,gyro_x_dps,gyro_y_dps,gyro_z_dps,gyro_magnitude_dps,angle_x_deg,angle_y_deg,angle_z_deg)
      expected_columns=14
      ;;
    jump_time,height_cm,flight_time_ms)
      expected_columns=3
      ;;
    jump_time,height_cm,flight_time_ms,takeoff_peak_g,flight_core_ms,minimum_acceleration_g,landing_acceleration_g)
      expected_columns=7
      ;;
    *)
      echo "Unknown CSV header in $file: $header" >&2
      return 1
      ;;
  esac

  awk -F, -v expected="$expected_columns" '
    NF != expected {
      print "Bad CSV line " NR " in " FILENAME ": " $0 > "/dev/stderr"
      bad = 1
    }
    END { exit bad }
  ' "$file"
}

pull_file() {
  remote_path="$1"
  prefix="$2"

  if ! adb shell run-as "$app_id" test -f "$remote_path"; then
    echo "Skip missing $remote_path"
    return 0
  fi

  target="$out_dir/${prefix}-${timestamp}.csv"
  tmp="$target.tmp"

  if adb exec-out run-as "$app_id" cat "$remote_path" > "$tmp" && validate_csv "$tmp"; then
    mv "$tmp" "$target"
    echo "$target"
  else
    rm -f "$tmp"
    echo "Failed to pull valid CSV from $remote_path" >&2
    return 1
  fi
}

pull_file "files/sessions/diagnostic-current.csv" "wmjump-diagnostic"
pull_file "files/sessions/jumps-current.csv" "wmjump-jumps"
