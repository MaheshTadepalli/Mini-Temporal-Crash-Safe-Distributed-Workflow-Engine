docker compose stop worker
# The client sends the same activity completion twice; the second response should be marked duplicate.
docker compose run --rm -e ENGINE_HOST=engine engine client duplicate
