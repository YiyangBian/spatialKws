package STOPKU.Query;

import java.util.List;

public class QueryGroup {
    private List<QueryInstance> queries;
    private int size;

    public QueryGroup(List<QueryInstance> queries) {
        this.queries = queries;
        this.size = queries.size();
    }

    public List<QueryInstance> getQueries() {
        return queries;
    }

    public int getSize() {
        return size;
    }
}