package de.tum.cit.aet.sjmreviewer.service;

import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;

final class Nodes {

	private Nodes() {
	}

	static String text(JsonNode node, String field, String fallback) {
		JsonNode value = node == null ? null : node.get(field);
		return value == null || value.isNull() || value.isObject() || value.isArray() ? fallback
				: value.asString();
	}

	static int number(JsonNode node, String field, int fallback) {
		JsonNode value = node == null ? null : node.get(field);
		return value != null && value.isNumber() ? value.intValue() : fallback;
	}

	static boolean flag(JsonNode node, String field) {
		JsonNode value = node == null ? null : node.get(field);
		return value != null && value.isBoolean() && value.booleanValue();
	}

	static boolean runsDiffer(JsonNode node) {
		List<JsonNode> runs = items(node, "run_scores");
		return runs.stream().filter(JsonNode::isNumber).map(JsonNode::intValue).distinct().count() > 1;
	}

	static List<JsonNode> items(JsonNode node, String field) {
		JsonNode value = node == null ? null : node.get(field);
		List<JsonNode> out = new ArrayList<>();
		if (value != null && value.isArray()) {
			for (int i = 0; i < value.size(); i++) {
				out.add(value.get(i));
			}
		}
		return out;
	}

	static List<String> texts(JsonNode node, String field) {
		List<String> out = new ArrayList<>();
		for (JsonNode item : items(node, field)) {
			if (item != null && !item.isNull() && !item.isObject() && !item.isArray()) {
				out.add(item.asString());
			}
		}
		return out;
	}
}
