/*
 * JRobotics v2 - World-Class General Purpose Robotics API
 * 
 * Copyright (c) 2025 Silvère Martin-Michiellot <silvere.martin@gmail.com>
 * Co-authored by Gemini AI Assistant
 * 
 * Licensed under the MIT License.
 * See LICENSE file in the project root for full license information.
 */
package org.jrobotics.processor.behavior;

import java.util.ArrayList;
import java.util.List;

/**
 * Sequence node - executes children in order.
 * 
 * <p>Returns SUCCESS only if all children succeed. Returns FAILURE on first child failure.</p>
 * 
 * @author Silvère Martin-Michiellot
 * @author Gemini AI Assistant
 * @version 2.0.0
 * @since 2.0.0
 */
public class Sequence implements BehaviorNode {
    
    private final String name;
    private final List<BehaviorNode> children = new ArrayList<>();
    private int currentIndex = 0;
    
    public Sequence(String name) {
        this.name = name;
    }
    
    /**
     * Adds a child node.
     * 
     * @param child the child node
     * @return this for chaining
     */
    public Sequence addChild(BehaviorNode child) {
        children.add(child);
        return this;
    }
    
    @Override
    public String getName() {
        return name;
    }
    
    @Override
    public Status execute(BehaviorContext context) {
        while (currentIndex < children.size()) {
            Status status = children.get(currentIndex).execute(context);
            
            if (status == Status.FAILURE) {
                currentIndex = 0;
                return Status.FAILURE;
            } else if (status == Status.RUNNING) {
                return Status.RUNNING;
            }
            
            // SUCCESS - move to next child
            currentIndex++;
        }
        
        currentIndex = 0;
        return Status.SUCCESS;
    }
    
    @Override
    public void reset() {
        currentIndex = 0;
        children.forEach(BehaviorNode::reset);
    }
}
