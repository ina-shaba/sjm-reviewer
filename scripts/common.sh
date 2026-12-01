export PATH="$PATH:/usr/local/bin:/opt/homebrew/bin:$HOME/.docker/bin"

BACKUPS="${SJM_REVIEWER_BACKUPS:-$HOME/SJM Reviewer backups}"

backups() {
  local folder
  for folder in "$BACKUPS"/[0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]_[0-9][0-9]-[0-9][0-9]-[0-9][0-9]; do
    [ -d "$folder" ] && basename "$folder"
  done
  return 0
}

finish() {
  echo
  read -r -p "Press Return to close this window. "
  exit "$1"
}

start_docker() {
  if ! command -v docker > /dev/null; then
    echo "Docker is not installed. Install Docker Desktop (https://www.docker.com/products/docker-desktop/), then start again."
    finish 1
  fi
  if ! docker info > /dev/null 2>&1; then
    echo "Starting Docker Desktop ..."
    open -a Docker
    for _ in $(seq 60); do
      docker info > /dev/null 2>&1 && break
      sleep 2
    done
    if ! docker info > /dev/null 2>&1; then
      echo "Docker Desktop did not start. Open it by hand, wait until it runs, then start again."
      finish 1
    fi
  fi
}
