IMAGE_NAME := backend-commerce
DOCKERFILE := Dockerfile
BUILD_CPUS := 8
BUILD_MEMORY := 12GB

build:
	container build \
		--file $(DOCKERFILE) \
		--tag $(IMAGE_NAME) \
		--cpus $(BUILD_CPUS) \
		--memory $(BUILD_MEMORY) \
		--progress plain \
		.

build-local:
	./docker/build-local.sh

build-all: build-local build

