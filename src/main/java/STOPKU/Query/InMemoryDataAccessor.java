package STOPKU.Query;

import STOPKU.indexing.Node;
import STOPKU.indexing.Quadtree;
import STOPKU.indexing.SpatialTweet;
import STOPKU.indexing.TweetGeneral;

import java.util.*;
import java.util.stream.Collectors;

public class InMemoryDataAccessor implements DataAccessor {

    private final Map<Integer, Node> nodeDataMap;
    private final Map<Integer, TweetGeneral> tweetDataMap;
    private final Map<String, Set<Integer>> keywordToTweetIdsMap;
    private final Map<Integer, Set<Integer>> tweetIdToNodeIdMap;
    private final Quadtree quadtree;

    public InMemoryDataAccessor(Map<Integer, Node> nodeDataMap,
                                Map<Integer, TweetGeneral> tweetDataMap,
                                Map<String, Set<Integer>> keywordToTweetIdsMap,
                                Map<Integer, Set<Integer>> tweetIdToNodeIdMap,
                                Quadtree quadtree) {
        this.nodeDataMap = nodeDataMap;
        this.tweetDataMap = tweetDataMap;
        this.keywordToTweetIdsMap = keywordToTweetIdsMap;
        this.tweetIdToNodeIdMap = tweetIdToNodeIdMap;
        this.quadtree = quadtree;
    }

    @Override
    public Node getNodeById(int nodeId) {
        return nodeDataMap.get(nodeId);
    }

    @Override
    public Set<Integer> getTweetIdsByKeyword(String keyword) {
        return keywordToTweetIdsMap.getOrDefault(keyword, Collections.emptySet());
    }

    @Override
    public Map<String, Set<Integer>> getTweetIdsByKeywords(String[] keywords) {
        Map<String, Set<Integer>> result = new HashMap<>();
        for (String keyword : keywords) {
            result.put(keyword, getTweetIdsByKeyword(keyword));
        }
        return result;
    }

    @Override
    public TweetGeneral getTweetById(int tweetId) {
        return tweetDataMap.get(tweetId);
    }

    @Override
    public boolean passNegativeTest(int tweetId, List<String[]> negKeywords) {
        TweetGeneral tweet = getTweetById(tweetId);
        if (tweet == null) {
            // 根据业务逻辑，推文不存在时视为通过或不通过
            return true;
        }

        String[] tweetStrings = tweet.get_strings();
        if (tweetStrings == null) {
            return true;
        }

        Set<String> tweetWords = Arrays.stream(tweetStrings)
                .filter(Objects::nonNull)
                .map(String::toLowerCase)
                .collect(Collectors.toSet());

        if (negKeywords == null) {
            return true;
        }

        for (String[] negPhrase : negKeywords) {
            if (negPhrase == null) {
                continue;
            }
            boolean containsAll = true;
            for (String negWord : negPhrase) {
                if (!tweetWords.contains(negWord.toLowerCase())) {
                    containsAll = false;
                    break;
                }
            }
            if (containsAll) {
                return false; // 推文包含负面短语，不通过测试
            }
        }
        return true;
    }

    @Override
    public double getSpatialScore(int tweetId, double lat, double lon, double alpha) {
        Set<Integer> nodeIds = tweetIdToNodeIdMap.get(tweetId);
        if (nodeIds != null) {
            for (Integer nodeId : nodeIds) {
                Node node = getNodeById(nodeId);
                if (node != null) {
                    SpatialTweet spatialTweet = node.get_id2spatial().get(tweetId);
                    if (spatialTweet != null) {
                        double distance = Node.compute_dist(lat, lon, spatialTweet.get_lat(), spatialTweet.get_lon());
                        double spatialScore = 1 - (distance / Quadtree.MAX_SPATIAL_DIST);
                        return spatialScore * alpha;
                    }
                }
            }
        }
        return 0.0; // 未找到推文或节点，返回 0
    }

    @Override
    public Node getLeafNode(SpatialTweet tweet) {
        if (quadtree != null) {
            return quadtree.search_path_to_leaf(tweet);
        }
        return null;
    }

    @Override
    public Map<String, Double> getTweetWeights(int tweetId) {
        TweetGeneral tweet = getTweetById(tweetId);
        if (tweet == null) {
            return null;
        }
        String[] words = tweet.get_words();
        double[] weights = tweet.get_weights();
        if (words != null && weights != null && words.length == weights.length) {
            Map<String, Double> keywordWeights = new HashMap<>();
            for (int i = 0; i < words.length; i++) {
                keywordWeights.put(words[i], weights[i]);
            }
            return keywordWeights;
        }
        return null;
    }
}